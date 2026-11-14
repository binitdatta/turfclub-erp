package com.rollingstone.turfclub.ap.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An invoice line: against a PO line (goods received not invoiced) or to an expense account. */
public class LineForm {

    private Long poLineId;

    /** required for expense lines; PO lines always use 2110 */
    private Long accountId;

    @NotBlank(message = "Enter the description")
    @Size(max = 255)
    private String description;

    @NotNull(message = "Enter the amount")
    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal amount;

    @NotNull
    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    public Long getPoLineId() { return poLineId; }
    public void setPoLineId(Long poLineId) { this.poLineId = poLineId; }
    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
}
