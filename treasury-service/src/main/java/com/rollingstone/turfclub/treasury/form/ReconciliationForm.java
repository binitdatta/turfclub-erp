package com.rollingstone.turfclub.treasury.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public class ReconciliationForm {

    @NotNull(message = "Select the bank account")
    private Long bankAccountId;

    @NotNull(message = "Enter the statement date")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate statementDate;

    /** empty: the closing balance of the last completed reconciliation (0 for the first) */
    @Digits(integer = 17, fraction = 2)
    private BigDecimal openingBalance;

    @NotNull(message = "Enter the statement closing balance")
    @Digits(integer = 17, fraction = 2)
    private BigDecimal closingBalance;

    public Long getBankAccountId() { return bankAccountId; }
    public void setBankAccountId(Long bankAccountId) { this.bankAccountId = bankAccountId; }
    public LocalDate getStatementDate() { return statementDate; }
    public void setStatementDate(LocalDate statementDate) { this.statementDate = statementDate; }
    public BigDecimal getOpeningBalance() { return openingBalance; }
    public void setOpeningBalance(BigDecimal openingBalance) { this.openingBalance = openingBalance; }
    public BigDecimal getClosingBalance() { return closingBalance; }
    public void setClosingBalance(BigDecimal closingBalance) { this.closingBalance = closingBalance; }
}
