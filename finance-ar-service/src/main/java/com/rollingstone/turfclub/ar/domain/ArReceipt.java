package com.rollingstone.turfclub.ar.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.BankAccountRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * financial_ar.ar_receipt - ARR-yyyy-nnnnnn into a bank account: PENDING (cheque) -> CLEARED (AR_RECEIPT) -> REVERSED
 * (AR_RECEIPT_REVERSAL, e.g. bounced). accounted_by_source: settled or credited in the source module (SRC-n / CRN-n).
 */
@Entity
@Table(name = "ar_receipt", catalog = "financial_ar")
public class ArReceipt extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private ArInvoice invoice;

    @Column(name = "receipt_reference", nullable = false, updatable = false, length = 100)
    private String receiptReference;

    @Column(name = "received_on", nullable = false)
    private LocalDate receivedOn;

    @Column(name = "amount", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = ReceiptStatus.PENDING.name();

    @Column(name = "journal_id")
    private Long journalId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bank_account_id", updatable = false)
    private BankAccountRef bankAccount;

    @Column(name = "accounted_by_source", nullable = false, updatable = false)
    private Boolean accountedBySource = Boolean.FALSE;

    public boolean is(ReceiptStatus s) {
        return s.name().equals(status);
    }

    public boolean isFromModule() {
        return Boolean.TRUE.equals(accountedBySource);
    }

    public ArInvoice getInvoice() { return invoice; }
    public void setInvoice(ArInvoice invoice) { this.invoice = invoice; }
    public String getReceiptReference() { return receiptReference; }
    public void setReceiptReference(String receiptReference) { this.receiptReference = receiptReference; }
    public LocalDate getReceivedOn() { return receivedOn; }
    public void setReceivedOn(LocalDate receivedOn) { this.receivedOn = receivedOn; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getJournalId() { return journalId; }
    public void setJournalId(Long journalId) { this.journalId = journalId; }
    public BankAccountRef getBankAccount() { return bankAccount; }
    public void setBankAccount(BankAccountRef bankAccount) { this.bankAccount = bankAccount; }
    public Boolean getAccountedBySource() { return accountedBySource; }
    public void setAccountedBySource(Boolean accountedBySource) { this.accountedBySource = accountedBySource; }
}
