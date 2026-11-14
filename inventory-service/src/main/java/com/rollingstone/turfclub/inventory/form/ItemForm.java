package com.rollingstone.turfclub.inventory.form;

import java.math.BigDecimal;

import com.rollingstone.turfclub.inventory.domain.InventoryItem;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class ItemForm {

    private Long id;
    private Long versionNo;

    @NotNull(message = "Select the category")
    private Long categoryId;

    @NotBlank
    @Size(max = 70)
    private String sku;

    @NotBlank
    @Size(max = 250)
    private String description;

    @NotBlank(message = "Select the unit")
    private String uom;

    @NotNull
    @DecimalMin("0.0000")
    @Digits(integer = 14, fraction = 4)
    private BigDecimal standardCost = BigDecimal.ZERO;

    @NotNull
    @DecimalMin("0.000")
    @Digits(integer = 15, fraction = 3)
    private BigDecimal reorderPoint = BigDecimal.ZERO;

    private boolean active = true;

    public static ItemForm from(InventoryItem i) {
        ItemForm f = new ItemForm();
        f.id = i.getId();
        f.versionNo = i.getVersionNo();
        f.categoryId = i.getCategory().getId();
        f.sku = i.getSku();
        f.description = i.getDescription();
        f.uom = i.getUom();
        f.standardCost = i.getStandardCost();
        f.reorderPoint = i.getReorderPoint();
        f.active = Boolean.TRUE.equals(i.getActive());
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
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
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
