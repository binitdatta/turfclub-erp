package com.rollingstone.turfclub.inventory.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.inventory.repository.InventoryItemRepository;
import com.rollingstone.turfclub.inventory.repository.StockLocationRepository;

@Service
@Transactional(readOnly = true)
public class InventoryDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final StockService stockService;
    private final InventoryItemRepository itemRepository;
    private final StockLocationRepository locationRepository;

    public InventoryDashboardService(StockService stockService, InventoryItemRepository itemRepository,
                                     StockLocationRepository locationRepository) {
        this.stockService = stockService;
        this.itemRepository = itemRepository;
        this.locationRepository = locationRepository;
    }

    public List<Stat> stats(int belowReorder) {
        List<Stat> stats = new ArrayList<>();
        stats.add(count("Active items", itemRepository.countActive(), "bi-box-seam", "/items"));
        stats.add(count("Locations", locationRepository.count(), "bi-geo-alt", "/setup/locations"));
        stats.add(new Stat("Stock value (standard cost)", stockService.stockValue(), true, "bi-cash-stack", "/stock"));
        stats.add(count("At / below reorder point", belowReorder, "bi-exclamation-triangle", "/stock/reorder"));
        stats.add(count("Movements today", stockService.movementsToday(), "bi-arrow-left-right", "/movements"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }
}
