package com.rollingstone.turfclub.procurement.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only view of inventory.item_category (owned by inventory-service). */
@Entity(name = "ItemCategoryRef")
@Immutable
@Table(name = "item_category", catalog = "inventory")
public class ItemCategoryRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "code")
    private String code;

    @Column(name = "name")
    private String name;

    protected ItemCategoryRef() {
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
}
