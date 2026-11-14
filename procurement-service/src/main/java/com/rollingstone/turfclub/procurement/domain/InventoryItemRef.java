package com.rollingstone.turfclub.procurement.domain;

import java.math.BigDecimal;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of inventory.inventory_item (owned by inventory-service) for order lines and pickers. */
@Entity(name = "InventoryItemRef")
@Immutable
@Table(name = "inventory_item", catalog = "inventory")
public class InventoryItemRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ItemCategoryRef category;

    @Column(name = "sku")
    private String sku;

    @Column(name = "description")
    private String description;

    @Column(name = "uom")
    private String uom;

    @Column(name = "standard_cost")
    private BigDecimal standardCost;

    @Column(name = "is_active")
    private Boolean active;

    protected InventoryItemRef() {
    }

    /** "FEED-OATS-25 Rolled oats, 25 kg bag" */
    public String getLabel() {
        return sku + " " + description;
    }

    public Long getId() { return id; }
    public ItemCategoryRef getCategory() { return category; }
    public String getSku() { return sku; }
    public String getDescription() { return description; }
    public String getUom() { return uom; }
    public BigDecimal getStandardCost() { return standardCost; }
    public Boolean getActive() { return active; }
}
