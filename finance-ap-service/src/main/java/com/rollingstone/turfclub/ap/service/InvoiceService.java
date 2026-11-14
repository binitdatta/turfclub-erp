package com.rollingstone.turfclub.ap.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.domain.ApInvoiceLine;
import com.rollingstone.turfclub.ap.domain.ApInvoiceStatus;
import com.rollingstone.turfclub.ap.domain.PurchaseOrderLineRef;
import com.rollingstone.turfclub.ap.domain.PurchaseOrderRef;
import com.rollingstone.turfclub.ap.domain.SupplierRef;
import com.rollingstone.turfclub.ap.form.InvoiceForm;
import com.rollingstone.turfclub.ap.form.LineForm;
import com.rollingstone.turfclub.ap.repository.ApInvoiceLineRepository;
import com.rollingstone.turfclub.ap.repository.ApInvoiceRepository;
import com.rollingstone.turfclub.ap.repository.PurchaseOrderLineRefRepository;
import com.rollingstone.turfclub.ap.repository.PurchaseOrderRefRepository;
import com.rollingstone.turfclub.ap.repository.SupplierRefRepository;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.lookup.GlAccountRefRepository;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Supplier invoices.
 * <ul>
 *   <li>Entered as DRAFT, optionally against a purchase order - "copy PO lines" drafts one line per order line for what
 *       has been received and not yet invoiced (account 2110 goods received not invoiced).</li>
 *   <li>APPROVE (not by the user who entered it): the lines (amount + tax) add up to the gross amount and no PO line is
 *       invoiced above its received value plus MATCH_TOLERANCE_PCT (three-way match: order, receipt, invoice).</li>
 *   <li>POST: accounting events - matched lines clear GRNI up to the open received value (AP_INVOICE_POSTED), anything
 *       above it is price variance (AP_PRICE_VARIANCE), expense lines go to their own accounts (AP_INVOICE_EXPENSE with
 *       the account as debit override), tax to AP_INVOICE_TAX; all credit 2100 accounts payable.</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class InvoiceService {

    public record InvoiceFilter(String q, String status, Long supplierId, LocalDate from, LocalDate to) {
    }

    /** Three-way match of one PO line on this invoice. */
    public record MatchRow(Long poLineId, String label, String description, BigDecimal receivedValue, BigDecimal invoicedElsewhere,
                           BigDecimal open, BigDecimal thisInvoice, BigDecimal limit, boolean ok) {
        public BigDecimal getVariance() {
            return thisInvoice.subtract(open);
        }
    }

    private final ApInvoiceRepository repository;
    private final ApInvoiceLineRepository lineRepository;
    private final SupplierRefRepository supplierRepository;
    private final PurchaseOrderRefRepository orderRepository;
    private final PurchaseOrderLineRefRepository orderLineRepository;
    private final GlAccountRefRepository accountRepository;
    private final AccountingEventPublisher publisher;
    private final ApSettings settings;

    public InvoiceService(ApInvoiceRepository repository, ApInvoiceLineRepository lineRepository, SupplierRefRepository supplierRepository,
                          PurchaseOrderRefRepository orderRepository, PurchaseOrderLineRefRepository orderLineRepository,
                          GlAccountRefRepository accountRepository, AccountingEventPublisher publisher, ApSettings settings) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.supplierRepository = supplierRepository;
        this.orderRepository = orderRepository;
        this.orderLineRepository = orderLineRepository;
        this.accountRepository = accountRepository;
        this.publisher = publisher;
        this.settings = settings;
    }

    public Page<ApInvoice> search(InvoiceFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ApInvoice> export(InvoiceFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public ApInvoice get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Supplier invoice " + id));
    }

    public List<ApInvoiceLine> lines(Long id) {
        return lineRepository.findByInvoice(id);
    }

    public List<SupplierRef> suppliers() {
        return supplierRepository.findAllWithParty();
    }

    public List<SupplierRef> activeSuppliers() {
        return supplierRepository.findActive();
    }

    public List<PurchaseOrderRef> invoiceableOrders() {
        return orderRepository.findInvoiceable();
    }

    public List<PurchaseOrderLineRef> orderLines(Long poId) {
        return orderLineRepository.findByOrder(poId);
    }

    public List<ApInvoice> ofOrder(Long poId) {
        return repository.findByOrder(poId);
    }

    /** Expense / asset accounts a non-PO line may use. */
    public List<GlAccountRef> expenseAccounts(Long entityId) {
        return accountRepository.findPosting(entityId, List.of("EXPENSE", "ASSET"));
    }

    public long countStatus(ApInvoiceStatus status) {
        return repository.countStatus(status.name());
    }

    @Transactional
    public ApInvoice create(InvoiceForm form) {
        SupplierRef supplier = supplierRepository.findWithParty(form.getSupplierId())
                .orElseThrow(() -> new IllegalArgumentException("Supplier " + form.getSupplierId() + " does not exist."));
        if (!supplier.isActive()) {
            throw new IllegalStateException("Supplier " + supplier.getSupplierCode() + " is " + supplier.getStatus() + " - invoices need an ACTIVE supplier.");
        }
        PurchaseOrderRef po = order(form.getPoId(), supplier);
        Long entityId = po != null ? po.getEntityId() : settings.defaultEntityId();
        String number = form.getInvoiceNumber().trim().toUpperCase(Locale.ROOT);
        if (repository.countNumber(entityId, supplier.getId(), number, null) > 0) {
            throw new IllegalArgumentException("Invoice " + number + " of " + supplier.getSupplierCode() + " is already entered.");
        }
        ApInvoice inv = new ApInvoice();
        inv.setEntityId(entityId);
        inv.setSupplier(supplier);
        inv.setPurchaseOrder(po);
        inv.setInvoiceNumber(number);
        inv.setInvoiceDate(form.getInvoiceDate());
        inv.setDueDate(dueDate(form, supplier));
        inv.setCurrency(po != null ? po.getCurrency() : form.getCurrency());
        inv.setGrossAmount(form.getGrossAmount() == null ? BigDecimal.ZERO.setScale(2) : form.getGrossAmount().setScale(2, RoundingMode.HALF_UP));
        inv = repository.save(inv);
        if (po != null && form.isCopyPoLines()) {
            GlAccountRef grni = grni(entityId);
            short no = 0;
            BigDecimal total = BigDecimal.ZERO;
            for (PurchaseOrderLineRef pl : orderLineRepository.findByOrder(po.getId())) {
                BigDecimal open = pl.getReceivedValue().subtract(nz(lineRepository.invoicedElsewhere(pl.getId(), 0L)));
                if (open.signum() <= 0) {
                    continue;
                }
                ApInvoiceLine l = new ApInvoiceLine();
                l.setInvoice(inv);
                l.setLineNo(++no);
                l.setPoLine(pl);
                l.setAccount(grni);
                l.setDescription(truncate(po.getPoNumber() + " " + pl.getLabel() + " " + pl.getItem().getDescription(), 255));
                l.setAmount(open);
                lineRepository.save(l);
                total = total.add(open);
            }
            if (form.getGrossAmount() == null) {
                inv.setGrossAmount(total);
            }
        }
        return inv;
    }

    @Transactional
    public ApInvoice updateHeader(InvoiceForm form) {
        ApInvoice inv = draft(form.getId());
        inv.assertVersion(form.getVersionNo());
        String number = form.getInvoiceNumber().trim().toUpperCase(Locale.ROOT);
        if (repository.countNumber(inv.getEntityId(), inv.getSupplier().getId(), number, inv.getId()) > 0) {
            throw new IllegalArgumentException("Invoice " + number + " of " + inv.getSupplier().getSupplierCode() + " is already entered.");
        }
        inv.setInvoiceNumber(number);
        inv.setInvoiceDate(form.getInvoiceDate());
        inv.setDueDate(dueDate(form, inv.getSupplier()));
        if (inv.getPurchaseOrder() == null) {
            inv.setCurrency(form.getCurrency());
        }
        if (form.getGrossAmount() != null) {
            inv.setGrossAmount(form.getGrossAmount().setScale(2, RoundingMode.HALF_UP));
        }
        return repository.save(inv);
    }

    @Transactional
    public ApInvoiceLine addLine(Long id, LineForm form) {
        ApInvoice inv = draft(id);
        ApInvoiceLine l = new ApInvoiceLine();
        l.setInvoice(inv);
        l.setLineNo((short) (lineRepository.maxLineNo(id) + 1));
        if (form.getPoLineId() != null) {
            if (inv.getPurchaseOrder() == null) {
                throw new IllegalArgumentException("This invoice has no purchase order - enter an expense line.");
            }
            PurchaseOrderLineRef pl = orderLineRepository.findById(form.getPoLineId())
                    .filter(x -> x.getPurchaseOrder().getId().equals(inv.getPurchaseOrder().getId()))
                    .orElseThrow(() -> new IllegalArgumentException("The order line belongs to another purchase order."));
            l.setPoLine(pl);
            l.setAccount(grni(inv.getEntityId()));
        } else {
            if (form.getAccountId() == null) {
                throw new IllegalArgumentException("Select the expense account.");
            }
            GlAccountRef a = accountRepository.findById(form.getAccountId())
                    .filter(x -> x.getEntityId().equals(inv.getEntityId()) && x.isUsable())
                    .orElseThrow(() -> new IllegalArgumentException("The account is not an active posting account of the invoice entity."));
            if (ApSettings.GRNI_ACCOUNT.equals(a.getAccountCode())) {
                throw new IllegalArgumentException("2110 is cleared only by lines matched to a purchase order line.");
            }
            l.setAccount(a);
        }
        l.setDescription(form.getDescription().trim());
        l.setAmount(form.getAmount().setScale(2, RoundingMode.HALF_UP));
        l.setTaxAmount(form.getTaxAmount().setScale(2, RoundingMode.HALF_UP));
        return lineRepository.save(l);
    }

    @Transactional
    public void removeLine(Long id, Long lineId) {
        draft(id);
        ApInvoiceLine l = lineRepository.findById(lineId).filter(x -> x.getInvoice().getId().equals(id))
                .orElseThrow(() -> new NotFoundException("Invoice line " + lineId));
        lineRepository.delete(l);
    }

    /** Lines grossed up (amount + tax) - so the user can see what the gross should be. */
    public BigDecimal linesTotal(List<ApInvoiceLine> lines) {
        return lines.stream().map(ApInvoiceLine::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Three-way match for every PO line this invoice charges. */
    public List<MatchRow> match(ApInvoice inv, List<ApInvoiceLine> lines) {
        BigDecimal tolerance = settings.tolerancePct(inv.getEntityId());
        Map<Long, List<ApInvoiceLine>> byPoLine = new LinkedHashMap<>();
        lines.stream().filter(ApInvoiceLine::isMatched).forEach(l -> byPoLine.computeIfAbsent(l.getPoLine().getId(), k -> new ArrayList<>()).add(l));
        List<MatchRow> rows = new ArrayList<>();
        for (List<ApInvoiceLine> group : byPoLine.values()) {
            PurchaseOrderLineRef pl = group.get(0).getPoLine();
            BigDecimal received = pl.getReceivedValue();
            BigDecimal elsewhere = nz(lineRepository.invoicedElsewhere(pl.getId(), inv.getId()));
            BigDecimal open = received.subtract(elsewhere).max(BigDecimal.ZERO);
            BigDecimal mine = group.stream().map(ApInvoiceLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal limit = open.multiply(BigDecimal.ONE.add(tolerance.movePointLeft(2))).setScale(2, RoundingMode.HALF_UP);
            rows.add(new MatchRow(pl.getId(), pl.getLabel(), pl.getItem().getDescription(), received, elsewhere, open, mine, limit,
                    mine.compareTo(limit) <= 0));
        }
        return rows;
    }

    /** APPROVE, REOPEN (approved -> draft), VOID. */
    @Transactional
    public ApInvoice changeStatus(Long id, String action, Long versionNo) {
        ApInvoice inv = repository.lockById(id).orElseThrow(() -> new NotFoundException("Supplier invoice " + id));
        inv.assertVersion(versionNo);
        switch (action) {
            case "APPROVE" -> {
                require(inv, ApInvoiceStatus.DRAFT, "approved");
                List<ApInvoiceLine> lines = lineRepository.findByInvoice(id);
                if (lines.isEmpty()) {
                    throw new IllegalStateException("Add the invoice lines before approving.");
                }
                BigDecimal total = linesTotal(lines);
                if (total.compareTo(inv.getGrossAmount()) != 0) {
                    throw new IllegalStateException("The lines add up to " + total + " but the invoice gross is " + inv.getGrossAmount()
                            + " - correct the lines or the gross amount.");
                }
                List<MatchRow> over = match(inv, lines).stream().filter(r -> !r.ok()).toList();
                if (!over.isEmpty()) {
                    MatchRow r = over.get(0);
                    throw new IllegalStateException("Line " + r.label() + " is invoiced at " + r.thisInvoice() + " but only " + r.open()
                            + " has been received and not invoiced (limit with tolerance " + r.limit() + ") - wait for the goods receipt or dispute the invoice.");
                }
                if (settings.isSeparateApprover() && ActorContext.currentActor().equalsIgnoreCase(inv.getCreatedBy())) {
                    throw new IllegalStateException("You entered this invoice - another user must approve it.");
                }
                inv.setStatus(ApInvoiceStatus.APPROVED.name());
            }
            case "REOPEN" -> {
                require(inv, ApInvoiceStatus.APPROVED, "reopened");
                inv.setStatus(ApInvoiceStatus.DRAFT.name());
            }
            case "VOID" -> {
                if (!(inv.is(ApInvoiceStatus.DRAFT) || inv.is(ApInvoiceStatus.APPROVED))) {
                    throw new IllegalStateException("A " + inv.getStatus() + " invoice cannot be voided - it is in the ledger already.");
                }
                inv.setStatus(ApInvoiceStatus.VOID.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return repository.save(inv);
    }

    /** POST an APPROVED invoice: accounting events, status POSTED. */
    @Transactional
    public ApInvoice post(Long id, Long versionNo) {
        ApInvoice inv = repository.lockById(id).orElseThrow(() -> new NotFoundException("Supplier invoice " + id));
        inv.assertVersion(versionNo);
        require(inv, ApInvoiceStatus.APPROVED, "posted");
        List<ApInvoiceLine> lines = lineRepository.findByInvoice(id);
        BigDecimal grni = BigDecimal.ZERO;
        BigDecimal variance = BigDecimal.ZERO;
        for (MatchRow r : match(inv, lines)) {
            BigDecimal cleared = r.thisInvoice().min(r.open());
            grni = grni.add(cleared);
            variance = variance.add(r.thisInvoice().subtract(cleared));
        }
        Map<String, BigDecimal> expense = new LinkedHashMap<>();
        lines.stream().filter(l -> !l.isMatched())
                .forEach(l -> expense.merge(l.getAccount().getAccountCode(), l.getAmount(), BigDecimal::add));
        BigDecimal tax = lines.stream().map(ApInvoiceLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String ref = inv.getReference();
        String text = inv.getInvoiceNumber() + " " + inv.getSupplier().getLabel();
        Long party = inv.getSupplier().getParty().getId();
        publish(inv, "AP_INVOICE_POSTED", ref + "-GRNI", grni, party, "Supplier invoice " + text + " - goods received", null);
        publish(inv, "AP_PRICE_VARIANCE", ref + "-PPV", variance, party, "Supplier invoice " + text + " - price variance", null);
        for (Map.Entry<String, BigDecimal> e : expense.entrySet()) {
            publish(inv, "AP_INVOICE_EXPENSE", ref + "-E" + e.getKey(), e.getValue(), party, "Supplier invoice " + text, e.getKey());
        }
        publish(inv, "AP_INVOICE_TAX", ref + "-TAX", tax, party, "Supplier invoice " + text + " - purchase tax", null);
        inv.setStatus(ApInvoiceStatus.POSTED.name());
        return repository.save(inv);
    }

    private void publish(ApInvoice inv, String code, String ref, BigDecimal amount, Long party, String text, String debitAccount) {
        if (amount.signum() > 0) {
            publisher.publish(inv.getEntityId(), code, ref, inv.getInvoiceDate(), inv.getCurrency(), amount, party,
                    truncate(text, 255), debitAccount, null);
        }
    }

    private PurchaseOrderRef order(Long poId, SupplierRef supplier) {
        if (poId == null) {
            return null;
        }
        PurchaseOrderRef po = orderRepository.findWithSupplier(poId)
                .orElseThrow(() -> new IllegalArgumentException("Purchase order " + poId + " does not exist."));
        if (!po.getSupplier().getId().equals(supplier.getId())) {
            throw new IllegalArgumentException(po.getPoNumber() + " is an order to " + po.getSupplier().getSupplierCode() + ", not " + supplier.getSupplierCode() + ".");
        }
        if (!po.isInvoiceable()) {
            throw new IllegalStateException(po.getPoNumber() + " is " + po.getStatus() + " - only sent orders are invoiced.");
        }
        return po;
    }

    private LocalDate dueDate(InvoiceForm form, SupplierRef supplier) {
        if (form.getDueDate() != null) {
            if (form.getDueDate().isBefore(form.getInvoiceDate())) {
                throw new IllegalArgumentException("The due date cannot be before the invoice date.");
            }
            return form.getDueDate();
        }
        int terms = supplier.getPaymentTermsDays() == null ? 30 : supplier.getPaymentTermsDays();
        return form.getInvoiceDate().plusDays(terms);
    }

    private GlAccountRef grni(Long entityId) {
        return accountRepository.findByCode(entityId, ApSettings.GRNI_ACCOUNT)
                .orElseThrow(() -> new IllegalStateException("GL account " + ApSettings.GRNI_ACCOUNT + " (goods received not invoiced) is missing."));
    }

    private ApInvoice draft(Long id) {
        ApInvoice inv = repository.lockById(id).orElseThrow(() -> new NotFoundException("Supplier invoice " + id));
        if (!inv.is(ApInvoiceStatus.DRAFT)) {
            throw new IllegalStateException("Invoice " + inv.getInvoiceNumber() + " is " + inv.getStatus() + " - it changes only while DRAFT.");
        }
        return inv;
    }

    private static void require(ApInvoice inv, ApInvoiceStatus status, String verb) {
        if (!inv.is(status)) {
            throw new IllegalStateException("Invoice " + inv.getInvoiceNumber() + " is " + inv.getStatus() + " - only a " + status + " invoice can be " + verb + ".");
        }
    }

    static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private Specification<ApInvoice> spec(InvoiceFilter f) {
        return Specs.<ApInvoice>all()
                .and(Specs.containsAny(f.q(), "invoiceNumber", "supplier.supplierCode", "supplier.party.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("supplier.id", f.supplierId()))
                .and(Specs.dateFrom("invoiceDate", f.from()))
                .and(Specs.dateTo("invoiceDate", f.to()));
    }
}
