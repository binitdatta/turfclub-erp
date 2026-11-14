package com.rollingstone.turfclub.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * inventory.stock_movement - the stock ledger (never updated or deleted, trg_stock_movement_guard_*). Stock on hand at a
 * location = movements into it - movements out of it (v_stock_on_hand). moved_at is venue local time.
 * reference_type / reference_id point at the source: GOODS_RECEIPT_LINE (purchasing), MANUAL, OPENING.
 */
@Entity
@Table(name = "stock_movement", catalog = "inventory")
public class StockMovement extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private InventoryItem item;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lot_id", updatable = false)
    private StockLot lot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_location_id", updatable = false)
    private StockLocation fromLocation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_location_id", updatable = false)
    private StockLocation toLocation;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "movement_type", nullable = false, updatable = false)
    private String movementType;

    @Column(name = "quantity", nullable = false, precision = 18, scale = 3, updatable = false)
    private BigDecimal quantity;

    @Column(name = "reference_type", length = 50, updatable = false)
    private String referenceType;

    @Column(name = "reference_id", updatable = false)
    private Long referenceId;

    @Column(name = "moved_at", nullable = false, updatable = false)
    private LocalDateTime movedAt;

    @Column(name = "unit_cost", nullable = false, precision = 18, scale = 4, updatable = false)
    private BigDecimal unitCost;

    /** quantity x unit cost, to the cent */
    public BigDecimal getValue() {
        return quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }

    /** "MOV-12" - source reference of its accounting event */
    public String getReference() {
        return "MOV-" + getId();
    }

    public InventoryItem getItem() { return item; }
    public void setItem(InventoryItem item) { this.item = item; }
    public StockLot getLot() { return lot; }
    public void setLot(StockLot lot) { this.lot = lot; }
    public StockLocation getFromLocation() { return fromLocation; }
    public void setFromLocation(StockLocation fromLocation) { this.fromLocation = fromLocation; }
    public StockLocation getToLocation() { return toLocation; }
    public void setToLocation(StockLocation toLocation) { this.toLocation = toLocation; }
    public String getMovementType() { return movementType; }
    public void setMovementType(String movementType) { this.movementType = movementType; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
    public String getReferenceType() { return referenceType; }
    public void setReferenceType(String referenceType) { this.referenceType = referenceType; }
    public Long getReferenceId() { return referenceId; }
    public void setReferenceId(Long referenceId) { this.referenceId = referenceId; }
    public LocalDateTime getMovedAt() { return movedAt; }
    public void setMovedAt(LocalDateTime movedAt) { this.movedAt = movedAt; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
}
