package com.rollingstone.turfclub.horse.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.horse.service.HorseDashboardService;

@Controller
public class HorseHomeController {

    private final HorseDashboardService dashboardService;
    private final ModuleAccess access;

    public HorseHomeController(HorseDashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("recent", dashboardService.recentHorses());
        }
        return "horse/home";
    }
}
