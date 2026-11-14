package com.rollingstone.turfclub.hospitality.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class MenuItemForm {

    private Long id;
    private Long versionNo;

    @NotBlank(message = "Enter the SKU")
    @Size(max = 60)
    private String sku;

    @NotBlank(message = "Enter the name")
    @Size(max = 160)
    private String name;

    @NotNull(message = "Enter the price")
    @DecimalMin("0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal price;

    private String taxCode = "STD";

    private boolean active = true;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
