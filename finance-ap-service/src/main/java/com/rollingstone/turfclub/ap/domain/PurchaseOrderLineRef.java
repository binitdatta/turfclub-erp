package com.rollingstone.turfclub.ap.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of procurement.purchase_order_line: ordered, received (by goods receipts) and the price. */
@Entity(name = "ApPurchaseOrderLineRef")
@Immutable
@Table(name = "purchase_order_line", catalog = "procurement")
public class PurchaseOrderLineRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "po_id")
    private PurchaseOrderRef purchaseOrder;

    @Column(name = "line_no")
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id")
    private ItemRef item;

    @Column(name = "ordered_qty")
    private BigDecimal orderedQty;

    @Column(name = "unit_price")
    private BigDecimal unitPrice;

    @Column(name = "received_qty")
    private BigDecimal receivedQty;

    protected PurchaseOrderLineRef() {
    }

    /** What has been received, at the order price - the most that may be invoiced (plus tolerance). */
    public BigDecimal getReceivedValue() {
        return receivedQty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getOrderedValue() {
        return orderedQty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    public String getLabel() {
        return "#" + lineNo + " " + (item == null ? "" : item.getSku());
    }

    public Long getId() { return id; }
    public PurchaseOrderRef getPurchaseOrder() { return purchaseOrder; }
    public Short getLineNo() { return lineNo; }
    public ItemRef getItem() { return item; }
    public BigDecimal getOrderedQty() { return orderedQty; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getReceivedQty() { return receivedQty; }
}
