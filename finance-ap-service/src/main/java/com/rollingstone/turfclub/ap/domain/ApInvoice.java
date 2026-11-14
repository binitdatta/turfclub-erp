package com.rollingstone.turfclub.ap.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * financial_ap.ap_invoice - a supplier's invoice. DRAFT (header and lines change) -> APPROVED (lines add up, matched)
 * -> POSTED (accounting events sent) -> PART_PAID -> PAID; VOID before posting. Fixed once approved (trigger).
 */
@Entity
@Table(name = "ap_invoice", catalog = "financial_ap")
public class ApInvoice extends AuditableEntity {

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private SupplierRef supplier;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "po_id")
    private PurchaseOrderRef purchaseOrder;

    @Column(name = "invoice_number", nullable = false, length = 80)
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

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false)
    private String status = ApInvoiceStatus.DRAFT.name();

    @Column(name = "journal_id")
    private Long journalId;

    public boolean is(ApInvoiceStatus s) {
        return s.name().equals(status);
    }

    public boolean isPayable() {
        return is(ApInvoiceStatus.POSTED) || is(ApInvoiceStatus.PART_PAID);
    }

    /** "AP-12" - the source reference of this invoice's accounting events. */
    public String getReference() {
        return "AP-" + getId();
    }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }
    public SupplierRef getSupplier() { return supplier; }
    public void setSupplier(SupplierRef supplier) { this.supplier = supplier; }
    public PurchaseOrderRef getPurchaseOrder() { return purchaseOrder; }
    public void setPurchaseOrder(PurchaseOrderRef purchaseOrder) { this.purchaseOrder = purchaseOrder; }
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
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getJournalId() { return journalId; }
    public void setJournalId(Long journalId) { this.journalId = journalId; }
}
