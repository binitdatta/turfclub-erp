package com.rollingstone.turfclub.treasury.web;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.treasury.service.ReconciliationService;
import com.rollingstone.turfclub.treasury.service.TreasuryDashboardService;
import com.rollingstone.turfclub.treasury.service.TreasuryDashboardService.Position;

@Controller
public class TreasuryHomeController {

    private final TreasuryDashboardService dashboard;
    private final ReconciliationService reconciliations;
    private final ModuleAccess access;

    public TreasuryHomeController(TreasuryDashboardService dashboard, ReconciliationService reconciliations, ModuleAccess access) {
        this.dashboard = dashboard;
        this.reconciliations = reconciliations;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            List<Position> positions = dashboard.positions();
            model.addAttribute("positions", positions);
            model.addAttribute("totalBook", dashboard.totalBook(positions));
            model.addAttribute("openRecs", reconciliations.countOpen());
            model.addAttribute("unmatched", positions.stream().mapToLong(Position::unmatched).sum());
        }
        return "treasury/home";
    }
}
