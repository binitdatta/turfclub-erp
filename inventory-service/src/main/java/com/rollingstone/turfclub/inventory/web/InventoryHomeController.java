package com.rollingstone.turfclub.inventory.web;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.inventory.service.InventoryDashboardService;
import com.rollingstone.turfclub.inventory.service.StockService;
import com.rollingstone.turfclub.inventory.service.StockService.Reorder;

@Controller
public class InventoryHomeController {

    private final InventoryDashboardService dashboardService;
    private final StockService stockService;
    private final ModuleAccess access;

    public InventoryHomeController(InventoryDashboardService dashboardService, StockService stockService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.stockService = stockService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            List<Reorder> reorder = stockService.belowReorder();
            model.addAttribute("stats", dashboardService.stats(reorder.size()));
            model.addAttribute("reorder", reorder);
            model.addAttribute("recent", stockService.recent());
        }
        return "inventory/home";
    }
}
