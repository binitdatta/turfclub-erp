package com.rollingstone.turfclub.ap.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** Pay an invoice (or, with dueBy, everything due by that date) out of a bank account. */
public class PaymentForm {

    /** empty: the open balance */
    @DecimalMin(value = "0.01", message = "The amount must be positive")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal amount;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paidOn;

    @NotNull(message = "Select the bank account")
    private Long bankAccountId;

    /** false: scheduled (PENDING), executed later */
    private boolean execute = true;

    /** payment run only */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dueBy;

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public LocalDate getPaidOn() { return paidOn; }
    public void setPaidOn(LocalDate paidOn) { this.paidOn = paidOn; }
    public Long getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(Long bankAccountId) { this.bankAccountId = bankAccountId; }
    public boolean isExecute() { return execute; }
    public void setExecute(boolean execute) { this.execute = execute; }
    public LocalDate getDueBy() { return dueBy; }
    public void setDueBy(LocalDate dueBy) { this.dueBy = dueBy; }
}
