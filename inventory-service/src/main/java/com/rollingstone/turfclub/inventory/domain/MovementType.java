package com.rollingstone.turfclub.inventory.domain;

/**
 * inventory.stock_movement.movement_type. Direction: RECEIPT into a location (from purchasing), ISSUE out of one
 * (consumed), TRANSFER from one to another, ADJUSTMENT into (count gain, opening stock) or out of one (count loss),
 * RETURN out of one back to the supplier.
 */
public enum MovementType {
    RECEIPT, ISSUE, TRANSFER, ADJUSTMENT, RETURN
}
