package com.rollingstone.turfclub.procurement.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public class OrderLineForm {

    @NotNull(message = "Select the item")
    private Long itemId;

    @NotNull(message = "Enter the quantity")
    @DecimalMin(value = "0.001", message = "The quantity must be positive")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal orderedQty;

    /** empty: the item's standard cost */
    @DecimalMin("0.0000")
    @Digits(integer = 14, fraction = 4)
    private BigDecimal unitPrice;

    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public BigDecimal getOrderedQty() { return orderedQty; }
    public void setOrderedQty(BigDecimal orderedQty) { this.orderedQty = orderedQty; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
}
