package com.rollingstone.turfclub.wagering.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.wagering.service.WageringDashboardService;

@Controller
public class WageringHomeController {

    private final WageringDashboardService dashboardService;
    private final ModuleAccess access;

    public WageringHomeController(WageringDashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("upcoming", dashboardService.upcoming());
        }
        return "wagering/home";
    }
}
