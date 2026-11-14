package com.rollingstone.turfclub.ap.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only view of inventory.inventory_item - SKU and description on matched lines. */
@Entity(name = "ApItemRef")
@Immutable
@Table(name = "inventory_item", catalog = "inventory")
public class ItemRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "sku")
    private String sku;

    @Column(name = "description")
    private String description;

    @Column(name = "uom")
    private String uom;

    protected ItemRef() {
    }

    public Long getId() { return id; }
    public String getSku() { return sku; }
    public String getDescription() { return description; }
    public String getUom() { return uom; }
}
