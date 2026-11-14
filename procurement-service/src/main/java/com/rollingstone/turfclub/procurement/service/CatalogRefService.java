package com.rollingstone.turfclub.procurement.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.InventoryGlClasses;
import com.rollingstone.turfclub.procurement.domain.InventoryItemRef;
import com.rollingstone.turfclub.procurement.domain.StockLocationRef;
import com.rollingstone.turfclub.procurement.repository.InventoryItemRefRepository;
import com.rollingstone.turfclub.procurement.repository.StockLocationRefRepository;

/** Items and stock locations as maintained by inventory-service (read-only here). */
@Service
@Transactional(readOnly = true)
public class CatalogRefService {

    private final InventoryItemRefRepository itemRepository;
    private final StockLocationRefRepository locationRepository;
    private final InventoryGlClasses glClasses;

    public CatalogRefService(InventoryItemRefRepository itemRepository, StockLocationRefRepository locationRepository,
                             InventoryGlClasses glClasses) {
        this.itemRepository = itemRepository;
        this.locationRepository = locationRepository;
        this.glClasses = glClasses;
    }

    public List<InventoryItemRef> activeItems() {
        return itemRepository.findActive();
    }

    public List<StockLocationRef> locations() {
        return locationRepository.findAllWithVenue();
    }

    /** An active item, or IllegalArgumentException. */
    public InventoryItemRef activeItem(Long id) {
        InventoryItemRef item = itemRepository.findWithCategory(id)
                .orElseThrow(() -> new IllegalArgumentException("Item " + id + " does not exist."));
        if (!Boolean.TRUE.equals(item.getActive())) {
            throw new IllegalArgumentException(item.getSku() + " is inactive - it cannot be ordered.");
        }
        return item;
    }

    public StockLocationRef location(Long id) {
        return locationRepository.findWithVenue(id).orElseThrow(() -> new IllegalArgumentException("Location " + id + " does not exist."));
    }

    public String glClassOf(InventoryItemRef item) {
        return glClasses.classOf(item.getCategory().getCode());
    }
}
