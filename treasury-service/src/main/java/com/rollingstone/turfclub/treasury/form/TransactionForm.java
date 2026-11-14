package com.rollingstone.turfclub.treasury.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** One statement line typed in by hand (positive: money in, negative: money out). */
public class TransactionForm {

    @NotNull(message = "Enter the value date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate valueDate;

    @NotBlank(message = "Enter the bank's reference")
    @Size(max = 120)
    private String bankReference;

    @NotNull(message = "Enter the amount")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal amount;

    @Size(max = 250)
    private String description;

    public LocalDate getValueDate() { return valueDate; }
    public void setValueDate(LocalDate valueDate) { this.valueDate = valueDate; }
    public String getBankReference() { return bankReference; }
    public void setBankReference(String bankReference) { this.bankReference = bankReference; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
