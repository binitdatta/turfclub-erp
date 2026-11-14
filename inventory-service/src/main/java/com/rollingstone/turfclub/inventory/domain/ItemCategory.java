package com.rollingstone.turfclub.inventory.domain;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** inventory.item_category - its GL class lives in reference data ITEM_CATEGORY_CLASS (see InventoryGlClasses). */
@Entity
@Table(name = "item_category", catalog = "inventory")
public class ItemCategory extends AuditableEntity {

    @Column(name = "code", nullable = false, length = 40, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    public String getLabel() {
        return code + " - " + name;
    }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
