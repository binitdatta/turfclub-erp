package com.rollingstone.turfclub.membership.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.membership.service.MemberService;
import com.rollingstone.turfclub.membership.service.MembershipDashboardService;

@Controller
public class MembershipHomeController {

    private final MembershipDashboardService dashboardService;
    private final MemberService memberService;
    private final ModuleAccess access;

    public MembershipHomeController(MembershipDashboardService dashboardService, MemberService memberService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.memberService = memberService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("expiring", memberService.expiringWithin(45));
            model.addAttribute("due", dashboardService.due());
        }
        return "membership/home";
    }
}
