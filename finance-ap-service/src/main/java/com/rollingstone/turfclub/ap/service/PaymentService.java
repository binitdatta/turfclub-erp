package com.rollingstone.turfclub.ap.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.domain.ApInvoiceStatus;
import com.rollingstone.turfclub.ap.domain.ApPayment;
import com.rollingstone.turfclub.ap.domain.PaymentStatus;
import com.rollingstone.turfclub.ap.form.PaymentForm;
import com.rollingstone.turfclub.ap.repository.ApInvoiceRepository;
import com.rollingstone.turfclub.ap.repository.ApPaymentRepository;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.BankAccountRef;
import com.rollingstone.turfclub.common.lookup.BankAccountRefRepository;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Supplier payments APP-yyyy-nnnnnn out of a treasury bank account. PENDING (scheduled) -> EXECUTED: AP_PAYMENT
 * Dr 2100 / Cr the bank's GL account; EXECUTED -> REVERSED: AP_PAYMENT_REVERSAL. The invoice follows the executed total:
 * POSTED, PART_PAID, PAID. Payments never exceed the open balance (service under the invoice lock, and trigger).
 */
@Service
@Transactional(readOnly = true)
public class PaymentService {

    public static final String PREFIX = "APP";

    public record PaymentFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    public record RunResult(int paid, BigDecimal total, List<String> errors) {
    }

    private final ApPaymentRepository repository;
    private final ApInvoiceRepository invoiceRepository;
    private final BankAccountRefRepository bankRepository;
    private final AccountingEventPublisher publisher;
    private final DocumentNumberService numbers;
    private final ApSettings settings;
    private final TransactionTemplate tx;

    public PaymentService(ApPaymentRepository repository, ApInvoiceRepository invoiceRepository, BankAccountRefRepository bankRepository,
                          AccountingEventPublisher publisher, DocumentNumberService numbers, ApSettings settings,
                          PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.invoiceRepository = invoiceRepository;
        this.bankRepository = bankRepository;
        this.publisher = publisher;
        this.numbers = numbers;
        this.settings = settings;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Page<ApPayment> search(PaymentFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ApPayment> export(PaymentFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<ApPayment> ofInvoice(Long invoiceId) {
        return repository.findByInvoice(invoiceId);
    }

    public List<BankAccountRef> bankAccounts() {
        return bankRepository.findActive();
    }

    /** Gross minus executed payments. */
    public BigDecimal balance(ApInvoice inv) {
        return inv.getGrossAmount().subtract(InvoiceService.nz(repository.executed(inv.getId())));
    }

    /** Gross minus PENDING and EXECUTED payments - what may still be paid. */
    public BigDecimal payable(ApInvoice inv) {
        return inv.getGrossAmount().subtract(InvoiceService.nz(repository.committed(inv.getId())));
    }

    public long countPending() {
        return repository.countPending();
    }

    public BigDecimal paidSince(LocalDate from) {
        return InvoiceService.nz(repository.paidSince(from)).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    public ApPayment pay(Long invoiceId, PaymentForm form) {
        ApInvoice inv = invoiceRepository.lockById(invoiceId).orElseThrow(() -> new NotFoundException("Supplier invoice " + invoiceId));
        if (!inv.isPayable()) {
            throw new IllegalStateException("Invoice " + inv.getInvoiceNumber() + " is " + inv.getStatus() + " - only POSTED invoices are paid.");
        }
        BankAccountRef bank = bankRepository.findWithAccount(form.getBankAccountId())
                .filter(BankAccountRef::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Select an ACTIVE bank account."));
        if (!bank.getCurrency().equals(inv.getCurrency())) {
            throw new IllegalArgumentException("The bank account is in " + bank.getCurrency() + ", the invoice in " + inv.getCurrency() + ".");
        }
        BigDecimal open = payable(inv);
        BigDecimal amount = form.getAmount() == null ? open : form.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new IllegalStateException("Nothing is left to pay on " + inv.getInvoiceNumber() + ".");
        }
        if (amount.compareTo(open) > 0) {
            throw new IllegalArgumentException("Only " + open + " is open on " + inv.getInvoiceNumber() + " (scheduled payments included).");
        }
        LocalDate on = form.getPaidOn() != null ? form.getPaidOn() : settings.today();
        ApPayment p = new ApPayment();
        p.setInvoice(inv);
        p.setBankAccount(bank);
        p.setAmount(amount);
        p.setPaidOn(on);
        p.setPaymentReference(numbers.next(inv.getEntityId(), PREFIX, on));
        p = repository.save(p);
        if (form.isExecute()) {
            executeLocked(p, inv, bank);
        }
        return p;
    }

    /** EXECUTE a scheduled payment, or REVERSE one (cancel when PENDING). */
    @Transactional
    public ApPayment changeStatus(Long id, String action, Long versionNo) {
        ApPayment p = repository.lockById(id).orElseThrow(() -> new NotFoundException("Payment " + id));
        p.assertVersion(versionNo);
        ApInvoice inv = invoiceRepository.lockById(p.getInvoice().getId()).orElseThrow();
        BankAccountRef bank = p.getBankAccount() == null ? null : bankRepository.findWithAccount(p.getBankAccount().getId()).orElse(null);
        switch (action) {
            case "EXECUTE" -> {
                if (!p.is(PaymentStatus.PENDING)) {
                    throw new IllegalStateException(p.getPaymentReference() + " is " + p.getStatus() + ".");
                }
                executeLocked(p, inv, bank);
            }
            case "REVERSE" -> {
                if (p.is(PaymentStatus.REVERSED)) {
                    throw new IllegalStateException(p.getPaymentReference() + " is already reversed.");
                }
                boolean executed = p.is(PaymentStatus.EXECUTED);
                p.setStatus(PaymentStatus.REVERSED.name());
                repository.saveAndFlush(p);
                if (executed) {
                    publisher.publish(inv.getEntityId(), "AP_PAYMENT_REVERSAL", p.getPaymentReference() + "-R", settings.today(),
                            inv.getCurrency(), p.getAmount(), inv.getSupplier().getParty().getId(),
                            "Payment reversed " + p.getPaymentReference() + " " + inv.getInvoiceNumber() + " " + inv.getSupplier().getSupplierCode(),
                            bank == null ? null : bank.getGlAccount().getAccountCode(), null);
                    refreshStatus(inv);
                }
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return p;
    }

    /** Payment run: pays the open balance of every POSTED / PART_PAID invoice due by the date, one transaction each. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public RunResult payDue(LocalDate dueBy, Long bankAccountId) {
        List<ApInvoice> due = invoiceRepository.findDue(dueBy);
        int paid = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<String> errors = new java.util.ArrayList<>();
        for (ApInvoice inv : due) {
            try {
                BigDecimal amount = tx.execute(status -> {
                    ApInvoice locked = invoiceRepository.lockById(inv.getId()).orElseThrow();
                    BigDecimal open = payable(locked);
                    if (open.signum() <= 0) {
                        return BigDecimal.ZERO;
                    }
                    PaymentForm f = new PaymentForm();
                    f.setBankAccountId(bankAccountId);
                    f.setAmount(open);
                    f.setExecute(true);
                    pay(locked.getId(), f);
                    return open;
                });
                if (amount != null && amount.signum() > 0) {
                    paid++;
                    total = total.add(amount);
                }
            } catch (RuntimeException ex) {
                errors.add(inv.getInvoiceNumber() + ": " + ex.getMessage());
            }
        }
        return new RunResult(paid, total, errors);
    }

    private void executeLocked(ApPayment p, ApInvoice inv, BankAccountRef bank) {
        p.setStatus(PaymentStatus.EXECUTED.name());
        repository.saveAndFlush(p);
        publisher.publish(inv.getEntityId(), "AP_PAYMENT", p.getPaymentReference(), p.getPaidOn(), inv.getCurrency(), p.getAmount(),
                inv.getSupplier().getParty().getId(),
                "Payment " + p.getPaymentReference() + " of " + inv.getInvoiceNumber() + " " + inv.getSupplier().getLabel(),
                null, bank == null ? null : bank.getGlAccount().getAccountCode());
        refreshStatus(inv);
    }

    /** POSTED / PART_PAID / PAID from the executed total. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refreshStatus(ApInvoice inv) {
        BigDecimal executed = InvoiceService.nz(repository.executed(inv.getId()));
        ApInvoiceStatus target = executed.signum() == 0 ? ApInvoiceStatus.POSTED
                : executed.compareTo(inv.getGrossAmount()) >= 0 ? ApInvoiceStatus.PAID : ApInvoiceStatus.PART_PAID;
        if (!inv.is(target)) {
            inv.setStatus(target.name());
            invoiceRepository.saveAndFlush(inv);
        }
    }

    private Specification<ApPayment> spec(PaymentFilter f) {
        return Specs.<ApPayment>all()
                .and(Specs.containsAny(f.q(), "paymentReference", "invoice.invoiceNumber", "invoice.supplier.party.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("paidOn", f.from()))
                .and(Specs.dateTo("paidOn", f.to()));
    }
}
