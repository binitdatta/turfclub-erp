package com.rollingstone.turfclub.inventory.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Manual movement: ISSUE (from), TRANSFER (from + to), ADJUSTMENT (GAIN into "to", LOSS out of "from"),
 * RETURN to supplier (from). Receipts come from purchasing.
 */
public class MovementForm {

    @NotBlank(message = "Select the movement type")
    private String movementType = "ISSUE";

    /** ADJUSTMENT only: GAIN or LOSS */
    private String direction = "LOSS";

    @NotNull(message = "Select the item")
    private Long itemId;

    private Long lotId;
    private Long fromLocationId;
    private Long toLocationId;

    @NotNull(message = "Enter the quantity")
    @DecimalMin(value = "0.001", message = "The quantity must be positive")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal quantity;

    public String getMovementType() { return movementType; }
    public void setMovementType(String movementType) { this.movementType = movementType; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }
    public Long getLotId() { return lotId; }
    public void setLotId(Long lotId) { this.lotId = lotId; }
    public Long getFromLocationId() { return fromLocationId; }
    public void setFromLocationId(Long fromLocationId) { this.fromLocationId = fromLocationId; }
    public Long getToLocationId() { return toLocationId; }
    public void setToLocationId(Long toLocationId) { this.toLocationId = toLocationId; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
}
