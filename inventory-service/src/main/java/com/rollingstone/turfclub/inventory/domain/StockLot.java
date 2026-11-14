package com.rollingstone.turfclub.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** inventory.stock_lot - a batch of an item (expiry, own unit cost); its cost is fixed once stock moved (trigger). */
@Entity
@Table(name = "stock_lot", catalog = "inventory")
public class StockLot extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private InventoryItem item;

    @Column(name = "lot_number", nullable = false, length = 80, updatable = false)
    private String lotNumber;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @Column(name = "unit_cost", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitCost;

    public String getLabel() {
        return lotNumber + (expiresOn == null ? "" : " (exp " + expiresOn + ")");
    }

    public InventoryItem getItem() { return item; }
    public void setItem(InventoryItem item) { this.item = item; }
    public String getLotNumber() { return lotNumber; }
    public void setLotNumber(String lotNumber) { this.lotNumber = lotNumber; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate expiresOn) { this.expiresOn = expiresOn; }
    public BigDecimal getUnitCost() { return unitCost; }
    public void setUnitCost(BigDecimal unitCost) { this.unitCost = unitCost; }
}
