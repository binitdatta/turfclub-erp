package com.rollingstone.turfclub.ap.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.ap.service.AgeingService;
import com.rollingstone.turfclub.ap.service.ApDashboardService;
import com.rollingstone.turfclub.common.security.ModuleAccess;

@Controller
public class ApHomeController {

    private final ApDashboardService dashboardService;
    private final AgeingService ageingService;
    private final ModuleAccess access;

    public ApHomeController(ApDashboardService dashboardService, AgeingService ageingService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.ageingService = ageingService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            AgeingService.Ageing ageing = ageingService.ageing(null, null);
            model.addAttribute("stats", dashboardService.stats(ageing));
            model.addAttribute("ageing", ageing);
            model.addAttribute("due", ageing.rows().stream().limit(12).toList());
            model.addAttribute("glCheck", ageingService.glCheck());
        }
        return "ap/home";
    }
}
