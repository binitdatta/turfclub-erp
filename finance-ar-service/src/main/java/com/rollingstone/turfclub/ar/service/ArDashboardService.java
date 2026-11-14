package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ar.domain.ArInvoiceStatus;

@Service
@Transactional(readOnly = true)
public class ArDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final InvoiceService invoices;
    private final ReceiptService receipts;
    private final ImportService imports;
    private final ArSettings settings;

    public ArDashboardService(InvoiceService invoices, ReceiptService receipts, ImportService imports, ArSettings settings) {
        this.invoices = invoices;
        this.receipts = receipts;
        this.imports = imports;
        this.settings = settings;
    }

    public List<Stat> stats(AgeingService.Ageing ageing) {
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Open receivables", ageing.total(), true, "bi-cash-coin", "/ageing"));
        BigDecimal overdue = ageing.total().subtract(ageing.totals().get(AgeingService.BUCKETS.get(0)));
        stats.add(new Stat("Overdue", overdue, true, "bi-exclamation-triangle", "/ageing"));
        stats.add(count("Draft invoices", invoices.countStatus(ArInvoiceStatus.DRAFT), "bi-pencil-square", "/invoices?status=DRAFT"));
        stats.add(count("Cheques not cleared", receipts.countPending(), "bi-hourglass-split", "/receipts?status=PENDING"));
        stats.add(new Stat("Received this month", receipts.receivedSince(settings.today().withDayOfMonth(1)), true, "bi-bank", "/receipts?status=CLEARED"));
        stats.add(count("Import exceptions", imports.countSkipped(), "bi-exclamation-octagon", "/imports?result=SKIPPED"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }
}
