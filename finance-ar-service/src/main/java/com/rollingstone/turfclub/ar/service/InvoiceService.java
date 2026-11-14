package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.domain.ArInvoiceLine;
import com.rollingstone.turfclub.ar.domain.ArInvoiceStatus;
import com.rollingstone.turfclub.ar.form.InvoiceForm;
import com.rollingstone.turfclub.ar.form.LineForm;
import com.rollingstone.turfclub.ar.repository.ArInvoiceLineRepository;
import com.rollingstone.turfclub.ar.repository.ArInvoiceRepository;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.lookup.GlAccountRefRepository;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;

import jakarta.persistence.EntityManager;

/**
 * Customer invoices raised in AR (ARI-yyyy-nnnnnn). DRAFT: lines change and the gross is their total. POST: one
 * AR_INVOICE_POSTED per revenue account (Dr the receivable 1210 / Cr the line's revenue account as override) and
 * AR_INVOICE_TAX for the tax (Cr 2500). VOID only while DRAFT. Invoices taken over from other modules are built by
 * {@link ImportService} and post nothing here.
 */
@Service
@Transactional(readOnly = true)
public class InvoiceService {

    public static final String PREFIX = "ARI";

    public record InvoiceFilter(String q, String status, String sourceModule, Long customerPartyId, LocalDate from, LocalDate to) {
    }

    private final ArInvoiceRepository repository;
    private final ArInvoiceLineRepository lineRepository;
    private final GlAccountRefRepository accountRepository;
    private final AccountingEventPublisher publisher;
    private final DocumentNumberService numbers;
    private final ArSettings settings;
    private final EntityManager entityManager;

    public InvoiceService(ArInvoiceRepository repository, ArInvoiceLineRepository lineRepository, GlAccountRefRepository accountRepository,
                          AccountingEventPublisher publisher, DocumentNumberService numbers, ArSettings settings, EntityManager entityManager) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.accountRepository = accountRepository;
        this.publisher = publisher;
        this.numbers = numbers;
        this.settings = settings;
        this.entityManager = entityManager;
    }

    public Page<ArInvoice> search(InvoiceFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ArInvoice> export(InvoiceFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public ArInvoice get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Customer invoice " + id));
    }

    public List<ArInvoiceLine> lines(Long id) {
        return lineRepository.findByInvoice(id);
    }

    public List<ArInvoice> openOfCustomer(Long partyId) {
        return repository.findOpenOfCustomer(partyId);
    }

    public List<GlAccountRef> revenueAccounts(Long entityId) {
        return accountRepository.findPosting(entityId, List.of("REVENUE"));
    }

    public long countStatus(ArInvoiceStatus status) {
        return repository.countStatus(status.name());
    }

    @Transactional
    public ArInvoice create(InvoiceForm form) {
        PartyRef customer = customer(form.getCustomerPartyId());
        Long entityId = settings.defaultEntityId();
        ArInvoice inv = new ArInvoice();
        inv.setEntityId(entityId);
        inv.setCustomer(customer);
        inv.setInvoiceDate(form.getInvoiceDate());
        inv.setDueDate(dueDate(form, entityId));
        inv.setCurrency(form.getCurrency());
        inv.setReceivableAccount(accountRepository.findByCode(entityId, ArSettings.RECEIVABLE_ACCOUNT)
                .orElseThrow(() -> new IllegalStateException("GL account " + ArSettings.RECEIVABLE_ACCOUNT + " is missing.")));
        inv.setInvoiceNumber(numbers.next(entityId, PREFIX, form.getInvoiceDate()));
        return repository.save(inv);
    }

    @Transactional
    public ArInvoice updateHeader(InvoiceForm form) {
        ArInvoice inv = draft(form.getId());
        inv.assertVersion(form.getVersionNo());
        inv.setCustomer(customer(form.getCustomerPartyId()));
        inv.setInvoiceDate(form.getInvoiceDate());
        inv.setDueDate(dueDate(form, inv.getEntityId()));
        inv.setCurrency(form.getCurrency());
        return repository.save(inv);
    }

    @Transactional
    public ArInvoiceLine addLine(Long id, LineForm form) {
        ArInvoice inv = draft(id);
        GlAccountRef a = accountRepository.findById(form.getAccountId())
                .filter(x -> x.getEntityId().equals(inv.getEntityId()) && x.isUsable() && "REVENUE".equals(x.getAccountType()))
                .orElseThrow(() -> new IllegalArgumentException("Select an active revenue account of the invoice entity."));
        ArInvoiceLine l = new ArInvoiceLine();
        l.setInvoice(inv);
        l.setLineNo((short) (lineRepository.maxLineNo(id) + 1));
        l.setAccount(a);
        l.setDescription(form.getDescription().trim());
        l.setAmount(form.getAmount().setScale(2, RoundingMode.HALF_UP));
        l.setTaxAmount(form.getTaxAmount().setScale(2, RoundingMode.HALF_UP));
        lineRepository.saveAndFlush(l);
        regross(inv);
        return l;
    }

    @Transactional
    public void removeLine(Long id, Long lineId) {
        ArInvoice inv = draft(id);
        ArInvoiceLine l = lineRepository.findById(lineId).filter(x -> x.getInvoice().getId().equals(id))
                .orElseThrow(() -> new NotFoundException("Invoice line " + lineId));
        lineRepository.delete(l);
        lineRepository.flush();
        regross(inv);
    }

    /** POST (accounting events) or VOID a DRAFT invoice. */
    @Transactional
    public ArInvoice changeStatus(Long id, String action, Long versionNo) {
        ArInvoice inv = repository.lockById(id).orElseThrow(() -> new NotFoundException("Customer invoice " + id));
        inv.assertVersion(versionNo);
        if (!inv.is(ArInvoiceStatus.DRAFT)) {
            throw new IllegalStateException(inv.getInvoiceNumber() + " is " + inv.getStatus() + " - only a DRAFT invoice can be " + action.toLowerCase() + "ed.");
        }
        switch (action) {
            case "POST" -> {
                List<ArInvoiceLine> lines = lineRepository.findByInvoice(id);
                if (lines.isEmpty() || inv.getGrossAmount().signum() <= 0) {
                    throw new IllegalStateException("Add the lines before posting " + inv.getInvoiceNumber() + ".");
                }
                inv.setStatus(ArInvoiceStatus.POSTED.name());
                repository.saveAndFlush(inv);
                publishInvoice(inv, lines);
            }
            case "VOID" -> {
                inv.setStatus(ArInvoiceStatus.VOID.name());
                repository.save(inv);
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return inv;
    }

    private void publishInvoice(ArInvoice inv, List<ArInvoiceLine> lines) {
        Map<String, BigDecimal> revenue = new LinkedHashMap<>();
        lines.forEach(l -> revenue.merge(l.getAccount().getAccountCode(), l.getAmount(), BigDecimal::add));
        BigDecimal tax = lines.stream().map(ArInvoiceLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String receivable = inv.getReceivableAccount().getAccountCode();
        String who = inv.getCustomer().getDisplayName();
        for (Map.Entry<String, BigDecimal> e : revenue.entrySet()) {
            if (e.getValue().signum() > 0) {
                publisher.publish(inv.getEntityId(), "AR_INVOICE_POSTED", inv.getInvoiceNumber() + "-R" + e.getKey(), inv.getInvoiceDate(),
                        inv.getCurrency(), e.getValue(), inv.getCustomer().getId(), "Invoice " + inv.getInvoiceNumber() + " " + who,
                        receivable, e.getKey());
            }
        }
        if (tax.signum() > 0) {
            publisher.publish(inv.getEntityId(), "AR_INVOICE_TAX", inv.getInvoiceNumber() + "-TAX", inv.getInvoiceDate(), inv.getCurrency(),
                    tax, inv.getCustomer().getId(), "Invoice " + inv.getInvoiceNumber() + " " + who + " - sales tax", receivable, null);
        }
    }

    private void regross(ArInvoice inv) {
        BigDecimal total = lineRepository.total(inv.getId());
        inv.setGrossAmount(total == null ? BigDecimal.ZERO.setScale(2) : total.setScale(2, RoundingMode.HALF_UP));
        repository.save(inv);
    }

    private PartyRef customer(Long partyId) {
        PartyRef p = entityManager.find(PartyRef.class, partyId);
        if (p == null) {
            throw new IllegalArgumentException("Party " + partyId + " does not exist.");
        }
        return p;
    }

    private LocalDate dueDate(InvoiceForm form, Long entityId) {
        if (form.getDueDate() != null) {
            if (form.getDueDate().isBefore(form.getInvoiceDate())) {
                throw new IllegalArgumentException("The due date cannot be before the invoice date.");
            }
            return form.getDueDate();
        }
        return form.getInvoiceDate().plusDays(settings.termsDays(entityId));
    }

    private ArInvoice draft(Long id) {
        ArInvoice inv = repository.lockById(id).orElseThrow(() -> new NotFoundException("Customer invoice " + id));
        if (!inv.is(ArInvoiceStatus.DRAFT)) {
            throw new IllegalStateException(inv.getInvoiceNumber() + " is " + inv.getStatus() + " - it changes only while DRAFT.");
        }
        return inv;
    }

    static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static String truncate(String s, int max) {
        return s == null ? null : s.length() <= max ? s : s.substring(0, max);
    }

    private Specification<ArInvoice> spec(InvoiceFilter f) {
        return Specs.<ArInvoice>all()
                .and(Specs.containsAny(f.q(), "invoiceNumber", "sourceReference", "customer.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("sourceModule", f.sourceModule()))
                .and(Specs.equal("customer.id", f.customerPartyId()))
                .and(Specs.dateFrom("invoiceDate", f.from()))
                .and(Specs.dateTo("invoiceDate", f.to()));
    }
}
