package com.rollingstone.turfclub.procurement.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** procurement.purchase_order_line - received_qty is kept by goods receipts (posted adds, reversed subtracts). */
@Entity
@Table(name = "purchase_order_line", catalog = "procurement")
public class PurchaseOrderLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(name = "line_no", nullable = false, updatable = false)
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private InventoryItemRef item;

    @Column(name = "ordered_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal orderedQty;

    @Column(name = "unit_price", nullable = false, precision = 18, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "received_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal receivedQty = BigDecimal.ZERO.setScale(3);

    public BigDecimal getOutstanding() {
        return orderedQty.subtract(receivedQty).max(BigDecimal.ZERO);
    }

    public BigDecimal getLineTotal() {
        return orderedQty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
    }

    public PurchaseOrder getPurchaseOrder() { return purchaseOrder; }
    public void setPurchaseOrder(PurchaseOrder purchaseOrder) { this.purchaseOrder = purchaseOrder; }
    public Short getLineNo() { return lineNo; }
    public void setLineNo(Short lineNo) { this.lineNo = lineNo; }
    public InventoryItemRef getItem() { return item; }
    public void setItem(InventoryItemRef item) { this.item = item; }
    public BigDecimal getOrderedQty() { return orderedQty; }
    public void setOrderedQty(BigDecimal orderedQty) { this.orderedQty = orderedQty; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public void setReceivedQty(BigDecimal receivedQty) { this.receivedQty = receivedQty; }
}
