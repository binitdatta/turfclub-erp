package com.rollingstone.turfclub.inventory.service;

import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.InventoryGlClasses;
import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.inventory.domain.InventoryItem;
import com.rollingstone.turfclub.inventory.domain.ItemCategory;
import com.rollingstone.turfclub.inventory.domain.StockLocation;
import com.rollingstone.turfclub.inventory.domain.StockLot;
import com.rollingstone.turfclub.inventory.form.CategoryForm;
import com.rollingstone.turfclub.inventory.form.ItemForm;
import com.rollingstone.turfclub.inventory.form.LocationForm;
import com.rollingstone.turfclub.inventory.form.LotForm;
import com.rollingstone.turfclub.inventory.repository.InventoryItemRepository;
import com.rollingstone.turfclub.inventory.repository.ItemCategoryRepository;
import com.rollingstone.turfclub.inventory.repository.StockLocationRepository;
import com.rollingstone.turfclub.inventory.repository.StockLotRepository;

import jakarta.persistence.EntityManager;

/**
 * Item master: categories (with their GL class), items, locations and lots. Category code, location venue / code and
 * lot number are fixed once created; SKU and unit once the item has stock movements (trigger).
 */
@Service
@Transactional(readOnly = true)
public class CatalogService {

    public static final String UOM_DOMAIN = "UOM";

    public record ItemFilter(String q, Long categoryId, Boolean active) {
    }

    private final ItemCategoryRepository categoryRepository;
    private final InventoryItemRepository itemRepository;
    private final StockLocationRepository locationRepository;
    private final StockLotRepository lotRepository;
    private final InventoryGlClasses glClasses;
    private final RefDataService refData;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;

    public CatalogService(ItemCategoryRepository categoryRepository, InventoryItemRepository itemRepository,
                          StockLocationRepository locationRepository, StockLotRepository lotRepository,
                          InventoryGlClasses glClasses, RefDataService refData, JdbcTemplate jdbc, EntityManager entityManager) {
        this.categoryRepository = categoryRepository;
        this.itemRepository = itemRepository;
        this.locationRepository = locationRepository;
        this.lotRepository = lotRepository;
        this.glClasses = glClasses;
        this.refData = refData;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
    }

    public List<ItemCategory> categories() {
        return categoryRepository.findAllOrdered();
    }

    public String glClassOf(ItemCategory category) {
        return glClasses.classOf(category.getCode());
    }

    public List<StockLocation> locations() {
        return locationRepository.findAllWithVenue();
    }

    public StockLocation location(Long id) {
        return locationRepository.findWithVenue(id).orElseThrow(() -> new NotFoundException("Location " + id));
    }

    public Page<InventoryItem> searchItems(ItemFilter filter, Pageable pageable) {
        return itemRepository.findAll(spec(filter), pageable);
    }

    public List<InventoryItem> exportItems(ItemFilter filter, Sort sort) {
        return itemRepository.findAll(spec(filter), sort);
    }

    public List<InventoryItem> activeItems() {
        return itemRepository.findActive();
    }

    public InventoryItem item(Long id) {
        return itemRepository.findWithCategory(id).orElseThrow(() -> new NotFoundException("Item " + id));
    }

    public List<StockLot> lots(Long itemId) {
        return lotRepository.findByItem(itemId);
    }

    @Transactional
    public ItemCategory saveCategory(CategoryForm form) {
        if (!InventoryGlClasses.CLASSES.contains(form.getGlClass())) {
            throw new IllegalArgumentException("GL class must be one of " + InventoryGlClasses.CLASSES + ".");
        }
        ItemCategory category;
        if (form.getId() == null) {
            String code = form.getCode().trim().toUpperCase(Locale.ROOT);
            if (categoryRepository.countCode(code) > 0) {
                throw new IllegalArgumentException("Category " + code + " already exists.");
            }
            category = new ItemCategory();
            category.setCode(code);
        } else {
            category = categoryRepository.findById(form.getId()).orElseThrow(() -> new NotFoundException("Category " + form.getId()));
            category.assertVersion(form.getVersionNo());
        }
        category.setName(form.getName().trim());
        ItemCategory saved = categoryRepository.save(category);
        // the category's GL class lives in reference data so every service (procurement too) resolves it the same way
        String actor = ActorContext.currentActor();
        jdbc.update("INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by) "
                + "SELECT d.id, ?, ?, 0, TRUE, ?, ? FROM reference_data.ref_domain d WHERE d.domain_code = ? "
                + "ON DUPLICATE KEY UPDATE value_label = VALUES(value_label), active = TRUE, updated_by = VALUES(updated_by)",
                saved.getCode(), form.getGlClass(), actor, actor, InventoryGlClasses.CATEGORY_DOMAIN);
        return saved;
    }

    @Transactional
    public InventoryItem saveItem(ItemForm form) {
        InventoryItem item = form.getId() == null ? new InventoryItem() : item(form.getId());
        item.assertVersion(form.getVersionNo());
        ItemCategory category = categoryRepository.findById(form.getCategoryId())
                .orElseThrow(() -> new IllegalArgumentException("Category " + form.getCategoryId() + " does not exist."));
        String sku = form.getSku().trim().toUpperCase(Locale.ROOT);
        if ((item.isNew() || !sku.equals(item.getSku())) && itemRepository.countSku(sku) > 0) {
            throw new IllegalArgumentException("SKU " + sku + " is already used.");
        }
        if (!refData.isValidKey(UOM_DOMAIN, form.getUom())) {
            throw new IllegalArgumentException("Unknown unit " + form.getUom() + " (reference data UOM).");
        }
        item.setCategory(category);
        item.setSku(sku);
        item.setDescription(form.getDescription().trim());
        item.setUom(form.getUom());
        item.setStandardCost(form.getStandardCost().setScale(4));
        item.setReorderPoint(form.getReorderPoint().setScale(3));
        item.setActive(form.isActive());
        return itemRepository.save(item);
    }

    @Transactional
    public StockLocation saveLocation(LocationForm form) {
        StockLocation location;
        if (form.getId() == null) {
            VenueRef venue = entityManager.find(VenueRef.class, form.getVenueId());
            if (venue == null) {
                throw new IllegalArgumentException("Venue " + form.getVenueId() + " does not exist.");
            }
            String code = form.getCode().trim().toUpperCase(Locale.ROOT);
            if (locationRepository.countCode(venue.getId(), code) > 0) {
                throw new IllegalArgumentException("Location " + code + " already exists at " + venue.getCode() + ".");
            }
            location = new StockLocation();
            location.setVenue(venue);
            location.setCode(code);
        } else {
            location = location(form.getId());
            location.assertVersion(form.getVersionNo());
        }
        location.setName(form.getName().trim());
        return locationRepository.save(location);
    }

    @Transactional
    public StockLot addLot(Long itemId, LotForm form) {
        InventoryItem item = item(itemId);
        String number = form.getLotNumber().trim().toUpperCase(Locale.ROOT);
        if (lotRepository.countNumber(itemId, number) > 0) {
            throw new IllegalArgumentException("Lot " + number + " already exists for " + item.getSku() + ".");
        }
        StockLot lot = new StockLot();
        lot.setItem(item);
        lot.setLotNumber(number);
        lot.setExpiresOn(form.getExpiresOn());
        lot.setUnitCost(form.getUnitCost().setScale(4));
        return lotRepository.save(lot);
    }

    private Specification<InventoryItem> spec(ItemFilter f) {
        return Specs.<InventoryItem>all()
                .and(Specs.containsAny(f.q(), "sku", "description"))
                .and(Specs.equal("category.id", f.categoryId()))
                .and(Specs.equal("active", f.active()));
    }
}
