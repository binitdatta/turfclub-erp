package com.rollingstone.turfclub.ar.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.domain.ArInvoiceStatus;
import com.rollingstone.turfclub.ar.domain.ArReceipt;
import com.rollingstone.turfclub.ar.domain.ReceiptStatus;
import com.rollingstone.turfclub.ar.form.ReceiptForm;
import com.rollingstone.turfclub.ar.repository.ArInvoiceRepository;
import com.rollingstone.turfclub.ar.repository.ArReceiptRepository;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.BankAccountRef;
import com.rollingstone.turfclub.common.lookup.BankAccountRefRepository;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;

/**
 * Customer receipts ARR-yyyy-nnnnnn into a treasury bank account. CLEARED posts AR_RECEIPT (Dr the bank's GL account /
 * Cr the invoice's receivable account - 1200 for members, 1210 otherwise); a cleared receipt that bounces is REVERSED
 * (AR_RECEIPT_REVERSAL). Receipts never exceed the open balance. Settlements taken over from a module cannot be reversed
 * here - reverse them where they were made.
 */
@Service
@Transactional(readOnly = true)
public class ReceiptService {

    public static final String PREFIX = "ARR";

    public record ReceiptFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    private final ArReceiptRepository repository;
    private final ArInvoiceRepository invoiceRepository;
    private final BankAccountRefRepository bankRepository;
    private final AccountingEventPublisher publisher;
    private final DocumentNumberService numbers;
    private final ArSettings settings;

    public ReceiptService(ArReceiptRepository repository, ArInvoiceRepository invoiceRepository, BankAccountRefRepository bankRepository,
                          AccountingEventPublisher publisher, DocumentNumberService numbers, ArSettings settings) {
        this.repository = repository;
        this.invoiceRepository = invoiceRepository;
        this.bankRepository = bankRepository;
        this.publisher = publisher;
        this.numbers = numbers;
        this.settings = settings;
    }

    public Page<ArReceipt> search(ReceiptFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ArReceipt> export(ReceiptFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<ArReceipt> ofInvoice(Long invoiceId) {
        return repository.findByInvoice(invoiceId);
    }

    public List<BankAccountRef> bankAccounts() {
        return bankRepository.findActive();
    }

    /** Gross minus cleared receipts. */
    public BigDecimal balance(ArInvoice inv) {
        return inv.getGrossAmount().subtract(InvoiceService.nz(repository.cleared(inv.getId())));
    }

    /** Gross minus PENDING and CLEARED receipts - what may still be received. */
    public BigDecimal receivable(ArInvoice inv) {
        return inv.getGrossAmount().subtract(InvoiceService.nz(repository.committed(inv.getId())));
    }

    public long countPending() {
        return repository.countPending();
    }

    public BigDecimal receivedSince(LocalDate from) {
        return InvoiceService.nz(repository.receivedSince(from)).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    public ArReceipt record(Long invoiceId, ReceiptForm form) {
        ArInvoice inv = invoiceRepository.lockById(invoiceId).orElseThrow(() -> new NotFoundException("Customer invoice " + invoiceId));
        if (!inv.isOpen()) {
            throw new IllegalStateException(inv.getInvoiceNumber() + " is " + inv.getStatus() + " - receipts are recorded against POSTED invoices.");
        }
        BankAccountRef bank = bankRepository.findWithAccount(form.getBankAccountId()).filter(BankAccountRef::isActive)
                .orElseThrow(() -> new IllegalArgumentException("Select an ACTIVE bank account."));
        if (!bank.getCurrency().equals(inv.getCurrency())) {
            throw new IllegalArgumentException("The bank account is in " + bank.getCurrency() + ", the invoice in " + inv.getCurrency() + ".");
        }
        BigDecimal open = receivable(inv);
        BigDecimal amount = form.getAmount() == null ? open : form.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new IllegalStateException("Nothing is left to receive on " + inv.getInvoiceNumber() + ".");
        }
        if (amount.compareTo(open) > 0) {
            throw new IllegalArgumentException("Only " + open + " is open on " + inv.getInvoiceNumber() + " (pending receipts included).");
        }
        LocalDate on = form.getReceivedOn() != null ? form.getReceivedOn() : settings.today();
        ArReceipt r = new ArReceipt();
        r.setInvoice(inv);
        r.setBankAccount(bank);
        r.setAmount(amount);
        r.setReceivedOn(on);
        r.setStatus(ReceiptStatus.PENDING.name());
        r.setReceiptReference(numbers.next(inv.getEntityId(), PREFIX, on));
        r = repository.saveAndFlush(r);
        if (!form.isPending()) {
            clearLocked(r, inv, bank);
        }
        return r;
    }

    /** CLEAR a pending receipt, or REVERSE one (a bounced cheque; cancels a PENDING one). */
    @Transactional
    public ArReceipt changeStatus(Long id, String action, Long versionNo) {
        ArReceipt r = repository.lockById(id).orElseThrow(() -> new NotFoundException("Receipt " + id));
        r.assertVersion(versionNo);
        if (r.isFromModule()) {
            throw new IllegalStateException(r.getReceiptReference() + " was settled in " + r.getInvoice().getSourceModule()
                    + " - change it there.");
        }
        ArInvoice inv = invoiceRepository.lockById(r.getInvoice().getId()).orElseThrow();
        BankAccountRef bank = r.getBankAccount() == null ? null : bankRepository.findWithAccount(r.getBankAccount().getId()).orElse(null);
        switch (action) {
            case "CLEAR" -> {
                if (!r.is(ReceiptStatus.PENDING)) {
                    throw new IllegalStateException(r.getReceiptReference() + " is " + r.getStatus() + ".");
                }
                clearLocked(r, inv, bank);
            }
            case "REVERSE" -> {
                if (r.is(ReceiptStatus.REVERSED)) {
                    throw new IllegalStateException(r.getReceiptReference() + " is already reversed.");
                }
                boolean cleared = r.is(ReceiptStatus.CLEARED);
                r.setStatus(ReceiptStatus.REVERSED.name());
                repository.saveAndFlush(r);
                if (cleared) {
                    publisher.publish(inv.getEntityId(), "AR_RECEIPT_REVERSAL", r.getReceiptReference() + "-R", settings.today(),
                            inv.getCurrency(), r.getAmount(), inv.getCustomer().getId(),
                            "Receipt reversed " + r.getReceiptReference() + " " + inv.getInvoiceNumber(),
                            inv.getReceivableAccount() == null ? null : inv.getReceivableAccount().getAccountCode(),
                            bank == null ? null : bank.getGlAccount().getAccountCode());
                    refreshStatus(inv);
                }
            }
            default -> throw new IllegalArgumentException("Unknown action " + action + ".");
        }
        return r;
    }

    private void clearLocked(ArReceipt r, ArInvoice inv, BankAccountRef bank) {
        r.setStatus(ReceiptStatus.CLEARED.name());
        repository.saveAndFlush(r);
        publisher.publish(inv.getEntityId(), "AR_RECEIPT", r.getReceiptReference(), r.getReceivedOn(), inv.getCurrency(), r.getAmount(),
                inv.getCustomer().getId(), "Receipt " + r.getReceiptReference() + " for " + inv.getInvoiceNumber() + " "
                        + inv.getCustomer().getDisplayName(),
                bank == null ? null : bank.getGlAccount().getAccountCode(),
                inv.getReceivableAccount() == null ? null : inv.getReceivableAccount().getAccountCode());
        refreshStatus(inv);
    }

    /** POSTED / PART_PAID / PAID from the cleared total. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refreshStatus(ArInvoice inv) {
        BigDecimal cleared = InvoiceService.nz(repository.cleared(inv.getId()));
        ArInvoiceStatus target = cleared.signum() == 0 ? ArInvoiceStatus.POSTED
                : cleared.compareTo(inv.getGrossAmount()) >= 0 ? ArInvoiceStatus.PAID : ArInvoiceStatus.PART_PAID;
        if (!inv.is(target)) {
            inv.setStatus(target.name());
            invoiceRepository.saveAndFlush(inv);
        }
    }

    private Specification<ArReceipt> spec(ReceiptFilter f) {
        return Specs.<ArReceipt>all()
                .and(Specs.containsAny(f.q(), "receiptReference", "invoice.invoiceNumber", "invoice.customer.displayName"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("receivedOn", f.from()))
                .and(Specs.dateTo("receivedOn", f.to()));
    }
}
