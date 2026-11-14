package com.rollingstone.turfclub.ar.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.ar.domain.ArInvoice;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Customer invoice header (the gross is always the sum of the lines). */
public class InvoiceForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the customer")
    private Long customerPartyId;

    @NotNull(message = "Enter the invoice date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate invoiceDate;

    /** empty: invoice date + TERMS_DAYS */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dueDate;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "Three-letter ISO code, e.g. USD")
    private String currency = "USD";

    public static InvoiceForm from(ArInvoice i) {
        InvoiceForm f = new InvoiceForm();
        f.id = i.getId();
        f.versionNo = i.getVersionNo();
        f.customerPartyId = i.getCustomer().getId();
        f.invoiceDate = i.getInvoiceDate();
        f.dueDate = i.getDueDate();
        f.currency = i.getCurrency();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getCustomerPartyId() { return customerPartyId; }
    public void setCustomerPartyId(Long customerPartyId) { this.customerPartyId = customerPartyId; }
    public LocalDate getInvoiceDate() { return invoiceDate; }
    public void setInvoiceDate(LocalDate invoiceDate) { this.invoiceDate = invoiceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}
