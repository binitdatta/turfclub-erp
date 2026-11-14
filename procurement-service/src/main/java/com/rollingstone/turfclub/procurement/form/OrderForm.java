package com.rollingstone.turfclub.procurement.form;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** New purchase order (header); also "order the requisition from supplier X". */
public class OrderForm {

    @NotNull(message = "Select the supplier")
    private Long supplierId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate orderedOn;

    @NotBlank
    @Pattern(regexp = "^[A-Z]{3}$", message = "Three-letter ISO code, e.g. USD")
    private String currency = "USD";

    public Long getSupplierId() { return supplierId; }
    public void setSupplierId(Long supplierId) { this.supplierId = supplierId; }
    public LocalDate getOrderedOn() { return orderedOn; }
    public void setOrderedOn(LocalDate orderedOn) { this.orderedOn = orderedOn; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
}
