package com.rollingstone.turfclub.racing.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.racing.service.RacingDashboardService;

@Controller
public class RacingHomeController {

    private final RacingDashboardService dashboardService;
    private final ModuleAccess access;

    public RacingHomeController(RacingDashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("upcoming", dashboardService.upcoming());
            model.addAttribute("running", dashboardService.running());
        }
        return "racing/home";
    }
}
