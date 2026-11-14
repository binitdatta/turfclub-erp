package com.rollingstone.turfclub.gl.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.gl.service.GlDashboardService;

@Controller
public class GlHomeController {

    private final GlDashboardService dashboardService;
    private final ModuleAccess access;

    public GlHomeController(GlDashboardService dashboardService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("recent", dashboardService.recentJournals());
        }
        return "gl/home";
    }
}
