package com.rollingstone.turfclub.ap.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * financial_ap.ap_invoice_line - a PO-matched line (po_line set, account 2110 goods received not invoiced) or an
 * expense line (its own expense account). Changeable only while the invoice is DRAFT (trigger).
 */
@Entity
@Table(name = "ap_invoice_line", catalog = "financial_ap")
public class ApInvoiceLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private ApInvoice invoice;

    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "po_line_id", updatable = false)
    private PurchaseOrderLineRef poLine;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "expense_account_id", nullable = false)
    private GlAccountRef account;

    @Column(name = "description", nullable = false, length = 255)
    private String description;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    public BigDecimal getTotal() {
        return amount.add(taxAmount);
    }

    public boolean isMatched() {
        return poLine != null;
    }

    public ApInvoice getInvoice() { return invoice; }
    public void setInvoice(ApInvoice invoice) { this.invoice = invoice; }
    public Short getLineNo() { return lineNo; }
    public void setLineNo(Short lineNo) { this.lineNo = lineNo; }
    public PurchaseOrderLineRef getPoLine() { return poLine; }
    public void setPoLine(PurchaseOrderLineRef poLine) { this.poLine = poLine; }
    public GlAccountRef getAccount() { return account; }
    public void setAccount(GlAccountRef account) { this.account = account; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
}
