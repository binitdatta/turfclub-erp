package com.rollingstone.turfclub.core.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.core.service.DashboardService;

/** Portal landing page: module tiles for the whole Turf Club ERP plus core statistics. */
@Controller
public class HomeController {

    private final DashboardService dashboardService;
    private final ModuleAccess access;

    public HomeController(DashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
        }
        return "core/home";
    }
}
