package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.rollingstone.turfclub.ar.domain.ArImport;
import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.domain.ArInvoiceLine;
import com.rollingstone.turfclub.ar.domain.ArInvoiceStatus;
import com.rollingstone.turfclub.ar.domain.ArReceipt;
import com.rollingstone.turfclub.ar.domain.ImportResult;
import com.rollingstone.turfclub.ar.domain.ReceiptStatus;
import com.rollingstone.turfclub.ar.repository.ArImportRepository;
import com.rollingstone.turfclub.ar.repository.ArInvoiceLineRepository;
import com.rollingstone.turfclub.ar.repository.ArInvoiceRepository;
import com.rollingstone.turfclub.ar.repository.ArReceiptRepository;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.refdata.RefValue;
import com.rollingstone.turfclub.common.security.ActorContext;

import jakarta.persistence.EntityManager;

/**
 * Takes over the receivables other modules have already put in the GL, so AR is the one sub-ledger of what customers
 * owe. Every ${turfclub.ar.import-ms} it reads POSTED accounting events whose MODULE:EVENT_CODE is listed in reference
 * domain AR_IMPORT_EVENT and records each in financial_ar.ar_import (unique per event - never imported twice):
 * <ul>
 *   <li>INVOICE - a POSTED invoice accounted_by_source; receivable = the event's posting-rule debit account, the line's
 *       account = its credit account (e.g. MEMBERSHIP_FEE: 1200 / 4200). No AR accounting.</li>
 *   <li>ADD:-SUFFIX - adds a line to the invoice of the reference without the suffix (POS_MEMBER_TAX: order-TAX).</li>
 *   <li>SETTLE:-SUFFIX - paid in the source module (MEMBERSHIP_RECEIPT): a CLEARED receipt SRC-n, no AR accounting.</li>
 *   <li>CREDIT:-SUFFIX - cancelled in the source module (EVENT_BOOKING_CANCEL): a credit CRN-n against the invoice.</li>
 * </ul>
 * Events that cannot be applied (no party, more than the open balance, no invoice) are recorded as SKIPPED with the
 * reason, for the AR team to settle by hand.
 */
@Service
@Transactional(readOnly = true)
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);

    public static final String DOMAIN = "AR_IMPORT_EVENT";

    public record ImportFilter(String q, String result) {
    }

    public record RunResult(int processed, Map<String, Integer> byResult) {
    }

    record Event(Long id, Long entityId, String module, String eventCode, String reference, LocalDate date, String currency,
                 BigDecimal amount, Long partyId, String description) {
        String key() {
            return module + ":" + eventCode;
        }
    }

    private final ArImportRepository repository;
    private final ArInvoiceRepository invoiceRepository;
    private final ArInvoiceLineRepository lineRepository;
    private final ArReceiptRepository receiptRepository;
    private final ReceiptService receiptService;
    private final RefDataService refData;
    private final DocumentNumberService numbers;
    private final ArSettings settings;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;
    private final TransactionTemplate tx;

    public ImportService(ArImportRepository repository, ArInvoiceRepository invoiceRepository, ArInvoiceLineRepository lineRepository,
                         ArReceiptRepository receiptRepository, ReceiptService receiptService, RefDataService refData,
                         DocumentNumberService numbers, ArSettings settings, JdbcTemplate jdbc, EntityManager entityManager,
                         PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.invoiceRepository = invoiceRepository;
        this.lineRepository = lineRepository;
        this.receiptRepository = receiptRepository;
        this.receiptService = receiptService;
        this.refData = refData;
        this.numbers = numbers;
        this.settings = settings;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Page<ArImport> search(ImportFilter filter, Pageable pageable) {
        Specification<ArImport> spec = Specs.<ArImport>all()
                .and(Specs.containsAny(filter.q(), "sourceReference", "eventCode", "sourceModule"))
                .and(Specs.equal("result", filter.result()));
        return repository.findAll(spec, pageable);
    }

    public long countSkipped() {
        return repository.countResult(ImportResult.SKIPPED.name());
    }

    /** The configured MODULE:EVENT_CODE -> action pairs. */
    public Map<String, String> rules() {
        Map<String, String> rules = new LinkedHashMap<>();
        for (RefValue v : refData.options(DOMAIN)) {
            rules.put(v.getValueKey(), v.getValueLabel());
        }
        return rules;
    }

    @Scheduled(initialDelayString = "${turfclub.ar.import-initial-delay-ms:20000}", fixedDelayString = "${turfclub.ar.import-ms:60000}")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void scheduled() {
        try {
            RunResult r = run();
            if (r.processed() > 0) {
                log.info("AR import: {} event(s) {}", r.processed(), r.byResult());
            }
        } catch (RuntimeException ex) {
            log.warn("AR import failed: {}", ex.getMessage());
        }
    }

    /** One pass over the not yet imported events (also the "Import now" button). */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public RunResult run() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        int[] processed = {0};
        ActorContext.runAs("system:ar-import", () -> {
            Map<String, String> rules = tx.execute(s -> rules());
            if (rules == null || rules.isEmpty()) {
                return;
            }
            for (Event e : pending(new ArrayList<>(rules.keySet()))) {
                try {
                    String result = tx.execute(s -> apply(e, rules.get(e.key())));
                    if (result != null) {
                        processed[0]++;
                        counts.merge(result, 1, Integer::sum);
                    }
                } catch (RuntimeException ex) {
                    log.warn("AR import of event {} ({}) failed: {}", e.id(), e.reference(), ex.getMessage());
                    String message = ex.getMessage();
                    tx.executeWithoutResult(s -> record(e, null, ImportResult.SKIPPED, "Failed: " + message));
                    processed[0]++;
                    counts.merge(ImportResult.SKIPPED.name(), 1, Integer::sum);
                }
            }
        });
        return new RunResult(processed[0], counts);
    }

    private List<Event> pending(List<String> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        String in = String.join(", ", Collections.nCopies(keys.size(), "?"));
        return jdbc.query("SELECT o.id, o.entity_id, o.source_module, o.event_code, o.source_reference, o.event_date, o.currency, o.amount, "
                + "o.party_id, o.description FROM integration.accounting_event_outbox o WHERE o.status = 'POSTED' "
                + "AND CONCAT(o.source_module, ':', o.event_code) IN (" + in + ") "
                + "AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_import a WHERE a.outbox_event_id = o.id) ORDER BY o.id LIMIT 200",
                (rs, n) -> new Event(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getDate(6).toLocalDate(), rs.getString(7), rs.getBigDecimal(8).setScale(2, RoundingMode.HALF_UP),
                        rs.getObject(9) == null ? null : rs.getLong(9), rs.getString(10)), keys.toArray());
    }

    /** Applies one event; returns the result, or null to leave it for a later pass (its invoice is not imported yet). */
    private String apply(Event e, String action) {
        if (repository.countEvent(e.id()) > 0) {
            return null;
        }
        String verb = action.contains(":") ? action.substring(0, action.indexOf(':')) : action;
        String suffix = action.contains(":") ? action.substring(action.indexOf(':') + 1) : "";
        return switch (verb) {
            case "INVOICE" -> invoice(e);
            case "ADD" -> addLine(e, suffix);
            case "SETTLE" -> settle(e, suffix, false);
            case "CREDIT" -> settle(e, suffix, true);
            default -> record(e, null, ImportResult.SKIPPED, "Unknown AR_IMPORT_EVENT action " + action);
        };
    }

    private String invoice(Event e) {
        if (e.partyId() == null) {
            return record(e, null, ImportResult.SKIPPED, "The event names no customer (party)");
        }
        ArInvoice existing = invoiceRepository.findBySource(e.entityId(), e.module(), e.reference()).orElse(null);
        if (existing != null) {
            return record(e, existing, ImportResult.SKIPPED, "Already invoiced as " + existing.getInvoiceNumber());
        }
        List<Long> accounts = ruleAccounts(e);
        if (accounts == null) {
            return record(e, null, ImportResult.SKIPPED, "No active posting rule " + e.key());
        }
        GlAccountRef receivable = entityManager.find(GlAccountRef.class, accounts.get(0));
        GlAccountRef revenue = entityManager.find(GlAccountRef.class, accounts.get(1));
        if (!"ASSET".equals(receivable.getAccountType())) {
            return record(e, null, ImportResult.SKIPPED, "The rule debits " + receivable.getLabel() + " - not a receivable");
        }
        ArInvoice inv = new ArInvoice();
        inv.setEntityId(e.entityId());
        inv.setCustomer(entityManager.getReference(PartyRef.class, e.partyId()));
        inv.setInvoiceDate(e.date());
        inv.setDueDate(e.date().plusDays(settings.termsDays(e.entityId())));
        inv.setCurrency(e.currency());
        inv.setSourceModule(e.module());
        inv.setSourceReference(e.reference());
        inv.setAccountedBySource(Boolean.TRUE);
        inv.setReceivableAccount(receivable);
        inv.setInvoiceNumber(numbers.next(e.entityId(), InvoiceService.PREFIX, e.date()));
        inv = invoiceRepository.saveAndFlush(inv);
        ArInvoiceLine l = new ArInvoiceLine();
        l.setInvoice(inv);
        l.setLineNo((short) 1);
        l.setAccount(revenue);
        l.setDescription(text(e));
        l.setAmount(e.amount());
        lineRepository.saveAndFlush(l);
        inv.setGrossAmount(e.amount());
        inv.setStatus(ArInvoiceStatus.POSTED.name());
        invoiceRepository.saveAndFlush(inv);
        return record(e, inv, ImportResult.INVOICED, null);
    }

    private String addLine(Event e, String suffix) {
        ArInvoice inv = base(e, suffix);
        if (inv == null) {
            return deferOrSkip(e, suffix);
        }
        List<Long> accounts = ruleAccounts(e);
        if (accounts == null) {
            return record(e, inv, ImportResult.SKIPPED, "No active posting rule " + e.key());
        }
        GlAccountRef account = entityManager.find(GlAccountRef.class, accounts.get(1));
        boolean tax = "LIABILITY".equals(account.getAccountType());
        ArInvoice locked = invoiceRepository.lockById(inv.getId()).orElseThrow();
        ArInvoiceLine l = new ArInvoiceLine();
        l.setInvoice(locked);
        l.setLineNo((short) (lineRepository.maxLineNo(locked.getId()) + 1));
        l.setAccount(account);
        l.setDescription(text(e));
        l.setAmount(tax ? BigDecimal.ZERO.setScale(2) : e.amount());
        l.setTaxAmount(tax ? e.amount() : BigDecimal.ZERO.setScale(2));
        lineRepository.saveAndFlush(l);
        locked.setGrossAmount(locked.getGrossAmount().add(e.amount()));
        invoiceRepository.saveAndFlush(locked);
        receiptService.refreshStatus(locked);
        return record(e, locked, ImportResult.ADDED, null);
    }

    private String settle(Event e, String suffix, boolean credit) {
        ArInvoice inv = base(e, suffix);
        if (inv == null) {
            return deferOrSkip(e, suffix);
        }
        ArInvoice locked = invoiceRepository.lockById(inv.getId()).orElseThrow();
        BigDecimal open = receiptService.receivable(locked);
        if (!locked.isOpen() || e.amount().compareTo(open) > 0) {
            return record(e, locked, ImportResult.SKIPPED, (credit ? "Credit " : "Settlement ") + e.amount() + " is more than the open "
                    + open + " of " + locked.getInvoiceNumber() + " (" + locked.getStatus() + ") - refund or allocate by hand");
        }
        ArReceipt r = new ArReceipt();
        r.setInvoice(locked);
        r.setReceiptReference((credit ? "CRN-" : "SRC-") + e.id());
        r.setReceivedOn(e.date());
        r.setAmount(e.amount());
        r.setStatus(ReceiptStatus.CLEARED.name());
        r.setAccountedBySource(Boolean.TRUE);
        receiptRepository.saveAndFlush(r);
        receiptService.refreshStatus(locked);
        return record(e, locked, credit ? ImportResult.CREDITED : ImportResult.SETTLED, null);
    }

    /** The invoice of the reference without the suffix (same entity and module). */
    private ArInvoice base(Event e, String suffix) {
        String ref = e.reference();
        if (suffix.isEmpty() || !ref.endsWith(suffix)) {
            return null;
        }
        return invoiceRepository.findBySource(e.entityId(), e.module(), ref.substring(0, ref.length() - suffix.length())).orElse(null);
    }

    /** Wait while the base event is still on its way (not posted or not imported yet); otherwise skip. */
    private String deferOrSkip(Event e, String suffix) {
        String baseRef = e.reference().endsWith(suffix) ? e.reference().substring(0, e.reference().length() - suffix.length()) : null;
        if (baseRef != null) {
            Long waiting = jdbc.queryForObject("SELECT COUNT(*) FROM integration.accounting_event_outbox o WHERE o.entity_id = ? "
                    + "AND o.source_module = ? AND o.source_reference = ? AND NOT EXISTS "
                    + "(SELECT 1 FROM financial_ar.ar_import a WHERE a.outbox_event_id = o.id)", Long.class,
                    e.entityId(), e.module(), baseRef);
            if (waiting != null && waiting > 0) {
                return null;
            }
        }
        return record(e, null, ImportResult.SKIPPED, "No AR invoice for " + (baseRef == null ? e.reference() : baseRef));
    }

    /** [debit account id, credit account id] of the event's posting rule, or null. */
    private List<Long> ruleAccounts(Event e) {
        List<List<Long>> rows = jdbc.query("SELECT r.debit_account_id, r.credit_account_id FROM financial_gl.posting_rule r "
                + "WHERE r.entity_id = ? AND r.source_module = ? AND r.event_code = ? AND r.active = TRUE",
                (rs, n) -> List.of(rs.getLong(1), rs.getLong(2)), e.entityId(), e.module(), e.eventCode());
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String record(Event e, ArInvoice invoice, ImportResult result, String message) {
        ArImport a = new ArImport();
        a.setOutboxEventId(e.id());
        a.setSourceModule(e.module());
        a.setEventCode(e.eventCode());
        a.setSourceReference(e.reference());
        a.setInvoice(invoice);
        a.setResult(result.name());
        a.setMessage(InvoiceService.truncate(message, 500));
        repository.save(a);
        return result.name();
    }

    private static String text(Event e) {
        String d = e.description() == null || e.description().isBlank() ? e.module() + " " + e.eventCode() + " " + e.reference() : e.description();
        return InvoiceService.truncate(d, 255);
    }
}
