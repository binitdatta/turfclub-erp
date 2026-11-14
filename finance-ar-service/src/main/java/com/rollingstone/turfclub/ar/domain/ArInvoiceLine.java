package com.rollingstone.turfclub.ar.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** financial_ar.ar_invoice_line - revenue account, amount, sales tax. Changeable only while the invoice is DRAFT. */
@Entity
@Table(name = "ar_invoice_line", catalog = "financial_ar")
public class ArInvoiceLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private ArInvoice invoice;

    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "revenue_account_id", nullable = false)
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

    public ArInvoice getInvoice() { return invoice; }
    public void setInvoice(ArInvoice invoice) { this.invoice = invoice; }
    public Short getLineNo() { return lineNo; }
    public void setLineNo(Short lineNo) { this.lineNo = lineNo; }
    public GlAccountRef getAccount() { return account; }
    public void setAccount(GlAccountRef account) { this.account = account; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
}
