package com.rollingstone.turfclub.ar.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * financial_ar.ar_invoice - ARI-yyyy-nnnnnn. Raised here (source AR: DRAFT -> POSTED posts AR_INVOICE_POSTED / TAX) or
 * taken over from another module's posted event (accounted_by_source: the revenue is in the GL already, AR keeps the
 * receivable and its collection). receivable_account is the account receipts credit (1210, or 1200 for members).
 */
@Entity
@Table(name = "ar_invoice", catalog = "financial_ar")
public class ArInvoice extends AuditableEntity {

    public static final String SOURCE_AR = "AR";

    @Column(name = "entity_id", nullable = false, updatable = false)
    private Long entityId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_party_id", nullable = false)
    private PartyRef customer;

    @Column(name = "invoice_number", nullable = false, updatable = false, length = 80)
    private String invoiceNumber;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "USD";

    @Column(name = "gross_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal grossAmount = BigDecimal.ZERO;

    @Column(name = "source_module", nullable = false, updatable = false, length = 50)
    private String sourceModule = SOURCE_AR;

    @Column(name = "source_reference", updatable = false, length = 100)
    private String sourceReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receivable_account_id")
    private GlAccountRef receivableAccount;

    @Column(name = "accounted_by_source", nullable = false, updatable = false)
    private Boolean accountedBySource = Boolean.FALSE;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = ArInvoiceStatus.DRAFT.name();

    @Column(name = "journal_id")
    private Long journalId;

    public boolean is(ArInvoiceStatus s) {
        return s.name().equals(status);
    }

    public boolean isOpen() {
        return is(ArInvoiceStatus.POSTED) || is(ArInvoiceStatus.PART_PAID);
    }

    public boolean isFromModule() {
        return Boolean.TRUE.equals(accountedBySource);
    }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public PartyRef getCustomer() { return customer; }
    public void setCustomer(PartyRef customer) { this.customer = customer; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String invoiceNumber) { this.invoiceNumber = invoiceNumber; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }
    public String getSourceModule() { return sourceModule; }
    public void setSourceModule(String sourceModule) { this.sourceModule = sourceModule; }
    public String getSourceReference() { return sourceReference; }
    public void setSourceReference(String sourceReference) { this.sourceReference = sourceReference; }
    public GlAccountRef getReceivableAccount() { return receivableAccount; }
    public void setReceivableAccount(GlAccountRef receivableAccount) { this.receivableAccount = receivableAccount; }
    public Boolean getAccountedBySource() { return accountedBySource; }
    public void setAccountedBySource(Boolean accountedBySource) { this.accountedBySource = accountedBySource; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getJournalId() { return journalId; }
    public void setJournalId(Long journalId) { this.journalId = journalId; }
}
