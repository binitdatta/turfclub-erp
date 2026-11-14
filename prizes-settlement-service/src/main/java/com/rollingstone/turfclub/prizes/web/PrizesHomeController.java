package com.rollingstone.turfclub.prizes.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.prizes.service.PrizesDashboardService;

@Controller
public class PrizesHomeController {

    private final PrizesDashboardService dashboardService;
    private final ModuleAccess access;

    public PrizesHomeController(PrizesDashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("races", dashboardService.races());
        }
        return "prizes/home";
    }
}
