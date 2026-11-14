package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.repository.ArInvoiceRepository;
import com.rollingstone.turfclub.ar.repository.ArReceiptRepository;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;

/**
 * AR ageing (open = gross - cleared receipts, by days past due) and the sub-ledger to GL check per receivable account
 * (1200 members, 1210 other): AR's open invoices on the account against its GL debit balance. Receivables of events not
 * (yet) imported into AR show as a difference.
 */
@Service
@Transactional(readOnly = true)
public class AgeingService {

    public static final List<String> BUCKETS = List.of("Not due", "1-30", "31-60", "61-90", "90+");

    public record Row(ArInvoice invoice, BigDecimal received, BigDecimal balance, long daysOverdue, String bucket) {
    }

    public record Ageing(LocalDate asOf, List<Row> rows, Map<String, BigDecimal> totals, BigDecimal total) {
    }

    public record GlCheck(String account, BigDecimal subLedger, BigDecimal glBalance, BigDecimal difference) {
    }

    private final ArInvoiceRepository invoiceRepository;
    private final ArReceiptRepository receiptRepository;
    private final GlBalanceReader gl;
    private final ArSettings settings;

    public AgeingService(ArInvoiceRepository invoiceRepository, ArReceiptRepository receiptRepository, GlBalanceReader gl, ArSettings settings) {
        this.invoiceRepository = invoiceRepository;
        this.receiptRepository = receiptRepository;
        this.gl = gl;
        this.settings = settings;
    }

    public Ageing ageing(LocalDate asOf, Long customerPartyId) {
        LocalDate day = asOf == null ? settings.today() : asOf;
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        BUCKETS.forEach(b -> totals.put(b, BigDecimal.ZERO));
        List<Row> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (ArInvoice inv : invoiceRepository.findOpen()) {
            if (customerPartyId != null && !customerPartyId.equals(inv.getCustomer().getId())) {
                continue;
            }
            BigDecimal received = InvoiceService.nz(receiptRepository.cleared(inv.getId()));
            BigDecimal balance = inv.getGrossAmount().subtract(received);
            if (balance.signum() <= 0) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(inv.getDueDate(), day);
            String bucket = days <= 0 ? BUCKETS.get(0) : days <= 30 ? BUCKETS.get(1) : days <= 60 ? BUCKETS.get(2)
                    : days <= 90 ? BUCKETS.get(3) : BUCKETS.get(4);
            rows.add(new Row(inv, received, balance, Math.max(0, days), bucket));
            totals.merge(bucket, balance, BigDecimal::add);
            total = total.add(balance);
        }
        return new Ageing(day, rows, totals, total);
    }

    /** One line per receivable account used by open invoices, plus 1200 / 1210 always. */
    public List<GlCheck> glCheck() {
        Map<String, BigDecimal> sub = new LinkedHashMap<>();
        sub.put("1200", BigDecimal.ZERO);
        sub.put(ArSettings.RECEIVABLE_ACCOUNT, BigDecimal.ZERO);
        for (Row r : ageing(null, null).rows()) {
            String code = r.invoice().getReceivableAccount() == null ? ArSettings.RECEIVABLE_ACCOUNT : r.invoice().getReceivableAccount().getAccountCode();
            sub.merge(code, r.balance(), BigDecimal::add);
        }
        Long entity = settings.defaultEntityId();
        List<GlCheck> out = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : sub.entrySet()) {
            BigDecimal glb = gl.balance(entity, e.getKey(), settings.today());
            out.add(new GlCheck(e.getKey(), e.getValue(), glb, glb.subtract(e.getValue())));
        }
        return out;
    }
}
