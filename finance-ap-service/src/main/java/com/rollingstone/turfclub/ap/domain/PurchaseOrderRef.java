package com.rollingstone.turfclub.ap.domain;

import java.time.LocalDate;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of procurement.purchase_order: invoices are matched against what was ordered and received. */
@Entity(name = "ApPurchaseOrderRef")
@Immutable
@Table(name = "purchase_order", catalog = "procurement")
public class PurchaseOrderRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "entity_id")
    private Long entityId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id")
    private SupplierRef supplier;

    @Column(name = "po_number")
    private String poNumber;

    @Column(name = "ordered_on")
    private LocalDate orderedOn;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency")
    private String currency;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected PurchaseOrderRef() {
    }

    public boolean isInvoiceable() {
        return "SENT".equals(status) || "PART_RECEIVED".equals(status) || "RECEIVED".equals(status);
    }

    public Long getId() { return id; }
    public Long getEntityId() { return entityId; }
    public SupplierRef getSupplier() { return supplier; }
    public String getPoNumber() { return poNumber; }
    public LocalDate getOrderedOn() { return orderedOn; }
    public String getCurrency() { return currency; }
    public String getStatus() { return status; }
}
