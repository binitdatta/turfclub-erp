package com.rollingstone.turfclub.ap.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.ap.domain.ApInvoice;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Supplier invoice header. With a purchase order and copyPoLines the lines are drafted from what was received. */
public class InvoiceForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the supplier")
    private Long supplierId;

    private Long poId;

    @NotBlank(message = "Enter the supplier's invoice number")
    @Size(max = 80)
    private String invoiceNumber;

    @NotNull(message = "Enter the invoice date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate invoiceDate;

    /** empty: invoice date + the supplier's payment terms */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dueDate;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "Three-letter ISO code, e.g. USD")
    private String currency = "USD";

    /** gross as printed on the invoice; empty with copyPoLines: the copied lines' total */
    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal grossAmount;

    private boolean copyPoLines = true;

    public static InvoiceForm from(ApInvoice i) {
        InvoiceForm f = new InvoiceForm();
        f.id = i.getId();
        f.versionNo = i.getVersionNo();
        f.supplierId = i.getSupplier().getId();
        f.poId = i.getPurchaseOrder() == null ? null : i.getPurchaseOrder().getId();
        f.invoiceNumber = i.getInvoiceNumber();
        f.invoiceDate = i.getInvoiceDate();
        f.dueDate = i.getDueDate();
        f.currency = i.getCurrency();
        f.grossAmount = i.getGrossAmount();
        f.copyPoLines = false;
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public Long getPoId() { return poId; }
    public void setPoId(Long poId) { this.poId = poId; }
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
    public boolean isCopyPoLines() { return copyPoLines; }
    public void setCopyPoLines(boolean copyPoLines) { this.copyPoLines = copyPoLines; }
}
