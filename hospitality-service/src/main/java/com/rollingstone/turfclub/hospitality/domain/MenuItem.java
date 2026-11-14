package com.rollingstone.turfclub.hospitality.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** hospitality.menu_item - price excludes sales tax; tax_code (reference data TAX_CODE) selects TAX_RATE_&lt;code&gt;. */
@Entity
@Table(name = "menu_item", catalog = "hospitality")
public class MenuItem extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "outlet_id", nullable = false, updatable = false)
    private Outlet outlet;

    @Column(name = "sku", nullable = false, length = 60, updatable = false)
    private String sku;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "price", nullable = false, precision = 18, scale = 2)
    private BigDecimal price;

    @Column(name = "tax_code", length = 30)
    private String taxCode;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    public String getLabel() {
        return name + " (" + sku + ")";
    }

    public Outlet getOutlet() { return outlet; }
    public void setOutlet(Outlet outlet) { this.outlet = outlet; }
    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getTaxCode() { return taxCode; }
    public void setTaxCode(String taxCode) { this.taxCode = taxCode; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
