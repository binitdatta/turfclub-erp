package com.rollingstone.turfclub.hospitality.service;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.hospitality.domain.DiningTable;
import com.rollingstone.turfclub.hospitality.domain.MenuItem;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.OutletType;
import com.rollingstone.turfclub.hospitality.form.MenuItemForm;
import com.rollingstone.turfclub.hospitality.form.OutletForm;
import com.rollingstone.turfclub.hospitality.form.TableForm;
import com.rollingstone.turfclub.hospitality.repository.DiningTableRepository;
import com.rollingstone.turfclub.hospitality.repository.MenuItemRepository;
import com.rollingstone.turfclub.hospitality.repository.OutletRepository;

import jakarta.persistence.EntityManager;

/** Outlets with their tables and menus. Venue, outlet code and item SKU are fixed once created. */
@Service
@Transactional(readOnly = true)
public class OutletService {

    public static final String TAX_DOMAIN = "TAX_CODE";

    private final OutletRepository repository;
    private final DiningTableRepository tableRepository;
    private final MenuItemRepository itemRepository;
    private final RefDataService refData;
    private final EntityManager entityManager;

    public OutletService(OutletRepository repository, DiningTableRepository tableRepository, MenuItemRepository itemRepository,
                         RefDataService refData, EntityManager entityManager) {
        this.repository = repository;
        this.tableRepository = tableRepository;
        this.itemRepository = itemRepository;
        this.refData = refData;
        this.entityManager = entityManager;
    }

    public List<Outlet> all() {
        return repository.findAllWithVenue();
    }

    public Outlet get(Long id) {
        return repository.findWithVenue(id).orElseThrow(() -> new NotFoundException("Outlet " + id));
    }

    public List<DiningTable> tables(Long outletId) {
        return tableRepository.findByOutlet(outletId);
    }

    public List<MenuItem> menu(Long outletId) {
        return itemRepository.findByOutlet(outletId);
    }

    public List<MenuItem> activeMenu(Long outletId) {
        return itemRepository.findActiveByOutlet(outletId);
    }

    @Transactional
    public Outlet save(OutletForm form) {
        Outlet outlet = form.getId() == null ? new Outlet() : get(form.getId());
        outlet.assertVersion(form.getVersionNo());
        OutletType.valueOf(form.getOutletType());
        if (outlet.isNew()) {
            VenueRef venue = entityManager.find(VenueRef.class, form.getVenueId());
            if (venue == null) {
                throw new IllegalArgumentException("Venue " + form.getVenueId() + " does not exist.");
            }
            String code = form.getCode().trim().toUpperCase(Locale.ROOT);
            if (repository.countCode(venue.getId(), code) > 0) {
                throw new IllegalArgumentException("Outlet " + code + " already exists at " + venue.getCode() + ".");
            }
            outlet.setVenue(venue);
            outlet.setCode(code);
        }
        outlet.setName(form.getName().trim());
        outlet.setOutletType(form.getOutletType());
        outlet.setCapacity(form.getCapacity());
        return repository.save(outlet);
    }

    @Transactional
    public DiningTable saveTable(Long outletId, TableForm form) {
        Outlet outlet = get(outletId);
        DiningTable table;
        if (form.getId() == null) {
            table = new DiningTable();
            table.setOutlet(outlet);
        } else {
            table = tableRepository.findById(form.getId()).orElseThrow(() -> new NotFoundException("Table " + form.getId()));
            if (!table.getOutlet().getId().equals(outletId)) {
                throw new IllegalArgumentException("The table belongs to another outlet.");
            }
            table.assertVersion(form.getVersionNo());
        }
        String code = form.getTableCode().trim().toUpperCase(Locale.ROOT);
        if (tableRepository.countCode(outletId, code, table.getId()) > 0) {
            throw new IllegalArgumentException("Table " + code + " already exists in " + outlet.getCode() + ".");
        }
        if (form.getSeatCount() > outlet.getCapacity()) {
            throw new IllegalArgumentException("A table cannot seat more than the outlet's capacity (" + outlet.getCapacity() + ").");
        }
        table.setTableCode(code);
        table.setSeatCount(form.getSeatCount().shortValue());
        table.setActive(form.isActive());
        return tableRepository.save(table);
    }

    @Transactional
    public MenuItem saveItem(Long outletId, MenuItemForm form) {
        Outlet outlet = get(outletId);
        MenuItem item;
        if (form.getId() == null) {
            String sku = form.getSku().trim().toUpperCase(Locale.ROOT);
            if (itemRepository.countSku(outletId, sku) > 0) {
                throw new IllegalArgumentException("SKU " + sku + " already exists in " + outlet.getCode() + ".");
            }
            item = new MenuItem();
            item.setOutlet(outlet);
            item.setSku(sku);
        } else {
            item = itemRepository.findById(form.getId()).orElseThrow(() -> new NotFoundException("Menu item " + form.getId()));
            if (!item.getOutlet().getId().equals(outletId)) {
                throw new IllegalArgumentException("The item belongs to another outlet.");
            }
            item.assertVersion(form.getVersionNo());
        }
        String taxCode = form.getTaxCode() == null || form.getTaxCode().isBlank() ? null : form.getTaxCode().trim();
        if (taxCode != null && !refData.isValidKey(TAX_DOMAIN, taxCode)) {
            throw new IllegalArgumentException("Unknown tax code " + taxCode + " (reference data " + TAX_DOMAIN + ").");
        }
        item.setName(form.getName().trim());
        item.setPrice(form.getPrice().setScale(2));
        item.setTaxCode(taxCode);
        item.setActive(form.isActive());
        return itemRepository.save(item);
    }
}
