package com.rollingstone.turfclub.ap.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.repository.ApInvoiceRepository;
import com.rollingstone.turfclub.ap.repository.ApPaymentRepository;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;

/**
 * AP ageing (open balance = gross - executed payments, by days past due) and the sub-ledger to GL check: the open AP
 * total against the credit balance of 2100 accounts payable. 2100 also carries payables raised outside AP (jockey
 * contract fees from Participants), so a difference is shown, not hidden.
 */
@Service
@Transactional(readOnly = true)
public class AgeingService {

    public static final List<String> BUCKETS = List.of("Not due", "1-30", "31-60", "61-90", "90+");
    public static final String AP_ACCOUNT = "2100";

    public record Row(ApInvoice invoice, BigDecimal paid, BigDecimal balance, long daysOverdue, String bucket) {
    }

    public record Ageing(LocalDate asOf, List<Row> rows, Map<String, BigDecimal> totals, BigDecimal total) {
    }

    public record GlCheck(BigDecimal subLedger, BigDecimal glBalance, BigDecimal difference) {
    }

    private final ApInvoiceRepository invoiceRepository;
    private final ApPaymentRepository paymentRepository;
    private final GlBalanceReader gl;
    private final ApSettings settings;

    public AgeingService(ApInvoiceRepository invoiceRepository, ApPaymentRepository paymentRepository, GlBalanceReader gl, ApSettings settings) {
        this.invoiceRepository = invoiceRepository;
        this.paymentRepository = paymentRepository;
        this.gl = gl;
        this.settings = settings;
    }

    public Ageing ageing(LocalDate asOf, Long supplierId) {
        LocalDate day = asOf == null ? settings.today() : asOf;
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        BUCKETS.forEach(b -> totals.put(b, BigDecimal.ZERO));
        List<Row> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (ApInvoice inv : invoiceRepository.findOpen()) {
            if (supplierId != null && !supplierId.equals(inv.getSupplier().getId())) {
                continue;
            }
            BigDecimal paid = InvoiceService.nz(paymentRepository.executed(inv.getId()));
            BigDecimal balance = inv.getGrossAmount().subtract(paid);
            if (balance.signum() <= 0) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(inv.getDueDate(), day);
            String bucket = days <= 0 ? BUCKETS.get(0) : days <= 30 ? BUCKETS.get(1) : days <= 60 ? BUCKETS.get(2)
                    : days <= 90 ? BUCKETS.get(3) : BUCKETS.get(4);
            rows.add(new Row(inv, paid, balance, Math.max(0, days), bucket));
            totals.merge(bucket, balance, BigDecimal::add);
            total = total.add(balance);
        }
        return new Ageing(day, rows, totals, total);
    }

    public GlCheck glCheck() {
        BigDecimal sub = ageing(null, null).total();
        BigDecimal glCredit = gl.balance(settings.defaultEntityId(), AP_ACCOUNT, settings.today()).negate();
        return new GlCheck(sub, glCredit, glCredit.subtract(sub));
    }
}
