package com.rollingstone.turfclub.procurement.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.procurement.domain.PoStatus;
import com.rollingstone.turfclub.procurement.domain.RequisitionStatus;

@Service
@Transactional(readOnly = true)
public class ProcurementDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final SupplierService suppliers;
    private final RequisitionService requisitions;
    private final PurchaseOrderService orders;
    private final ReceiptService receipts;
    private final ProcurementSettings settings;

    public ProcurementDashboardService(SupplierService suppliers, RequisitionService requisitions, PurchaseOrderService orders,
                                       ReceiptService receipts, ProcurementSettings settings) {
        this.suppliers = suppliers;
        this.requisitions = requisitions;
        this.orders = orders;
        this.receipts = receipts;
        this.settings = settings;
    }

    public List<Stat> stats() {
        List<Stat> stats = new ArrayList<>();
        stats.add(count("Active suppliers", suppliers.countActive(), "bi-truck", "/suppliers?status=ACTIVE"));
        stats.add(count("Requisitions to approve", requisitions.countStatus(RequisitionStatus.SUBMITTED), "bi-clipboard-check", "/requisitions?status=SUBMITTED"));
        stats.add(count("Draft orders", orders.countStatus(PoStatus.DRAFT), "bi-pencil-square", "/orders?status=DRAFT"));
        stats.add(count("Approved, not sent", orders.countStatus(PoStatus.APPROVED), "bi-send", "/orders?status=APPROVED"));
        stats.add(count("Open orders", orders.countStatus(PoStatus.SENT) + orders.countStatus(PoStatus.PART_RECEIVED), "bi-hourglass-split", "/orders?status=SENT"));
        stats.add(new Stat("Still to receive (value)", orders.openValue(), true, "bi-cash-stack", "/orders?status=PART_RECEIVED"));
        stats.add(count("Receipts posted today", receipts.postedSince(settings.clubNow().toLocalDate().atStartOfDay()), "bi-box-arrow-in-down", "/receipts?status=POSTED"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }
}
