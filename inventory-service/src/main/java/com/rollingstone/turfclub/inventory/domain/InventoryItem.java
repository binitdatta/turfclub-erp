package com.rollingstone.turfclub.inventory.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * inventory.inventory_item - standard_cost DECIMAL(18,4) values issues and adjustments without a lot; reorder_point is
 * compared with the stock on hand across all locations. SKU and unit are fixed once stock has moved (trigger).
 */
@Entity
@Table(name = "inventory_item", catalog = "inventory")
public class InventoryItem extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private ItemCategory category;

    @Column(name = "sku", nullable = false, length = 70)
    private String sku;

    @Column(name = "description", nullable = false, length = 250)
    private String description;

    @Column(name = "uom", nullable = false, length = 20)
    private String uom;

    @Column(name = "standard_cost", nullable = false, precision = 18, scale = 4)
    private BigDecimal standardCost = BigDecimal.ZERO;

    @Column(name = "reorder_point", nullable = false, precision = 18, scale = 3)
    private BigDecimal reorderPoint = BigDecimal.ZERO;

    @Column(name = "is_active", nullable = false)
    private Boolean active = Boolean.TRUE;

    /** "FEED-OATS-25 Rolled oats, 25 kg bag" */
    public String getLabel() {
        return sku + " " + description;
    }

    public ItemCategory getCategory() { return category; }
    public void setCategory(ItemCategory category) { this.category = category; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getUom() { return uom; }
    public void setUom(String uom) { this.uom = uom; }
    public BigDecimal getStandardCost() { return standardCost; }
    public void setStandardCost(BigDecimal standardCost) { this.standardCost = standardCost; }
    public BigDecimal getReorderPoint() { return reorderPoint; }
    public void setReorderPoint(BigDecimal reorderPoint) { this.reorderPoint = reorderPoint; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
