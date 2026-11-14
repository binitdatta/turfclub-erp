package com.rollingstone.turfclub.procurement.form;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public class RequisitionLineForm {

    @NotNull(message = "Select the item")
    private Long itemId;

    @NotNull(message = "Enter the quantity")
    @DecimalMin(value = "0.001", message = "The quantity must be positive")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal quantity;

    /** empty: the item's standard cost */
    @DecimalMin("0.0000")
    @Digits(integer = 14, fraction = 4)
    private BigDecimal estimatedUnitCost;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate neededBy;

    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
    public BigDecimal getEstimatedUnitCost() { return estimatedUnitCost; }
    public void setEstimatedUnitCost(BigDecimal estimatedUnitCost) { this.estimatedUnitCost = estimatedUnitCost; }
    public LocalDate getNeededBy() { return neededBy; }
    public void setNeededBy(LocalDate neededBy) { this.neededBy = neededBy; }
}
