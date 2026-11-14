package com.rollingstone.turfclub.ap.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ap.domain.ApInvoiceStatus;

@Service
@Transactional(readOnly = true)
public class ApDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final InvoiceService invoices;
    private final PaymentService payments;
    private final ApSettings settings;

    public ApDashboardService(InvoiceService invoices, PaymentService payments, ApSettings settings) {
        this.invoices = invoices;
        this.payments = payments;
        this.settings = settings;
    }

    public List<Stat> stats(AgeingService.Ageing ageing) {
        List<Stat> stats = new ArrayList<>();
        stats.add(count("Draft invoices", invoices.countStatus(ApInvoiceStatus.DRAFT), "bi-pencil-square", "/invoices?status=DRAFT"));
        stats.add(count("Approved, to post", invoices.countStatus(ApInvoiceStatus.APPROVED), "bi-check2-square", "/invoices?status=APPROVED"));
        stats.add(new Stat("Open payables", ageing.total(), true, "bi-cash-stack", "/ageing"));
        BigDecimal overdue = ageing.total().subtract(ageing.totals().get(AgeingService.BUCKETS.get(0)));
        stats.add(new Stat("Overdue", overdue, true, "bi-exclamation-triangle", "/ageing"));
        stats.add(count("Scheduled payments", payments.countPending(), "bi-hourglass-split", "/payments?status=PENDING"));
        stats.add(new Stat("Paid this month", payments.paidSince(settings.today().withDayOfMonth(1)), true, "bi-send-check", "/payments?status=EXECUTED"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }
}
