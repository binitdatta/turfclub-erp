package com.rollingstone.turfclub.procurement.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.procurement.service.ProcurementDashboardService;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService;
import com.rollingstone.turfclub.procurement.service.ReceiptService;

@Controller
public class ProcurementHomeController {

    private final ProcurementDashboardService dashboardService;
    private final PurchaseOrderService orderService;
    private final ReceiptService receiptService;
    private final ModuleAccess access;

    public ProcurementHomeController(ProcurementDashboardService dashboardService, PurchaseOrderService orderService,
                                     ReceiptService receiptService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.orderService = orderService;
        this.receiptService = receiptService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("openOrders", orderService.open());
            model.addAttribute("receipts", receiptService.recent());
        }
        return "procurement/home";
    }
}
