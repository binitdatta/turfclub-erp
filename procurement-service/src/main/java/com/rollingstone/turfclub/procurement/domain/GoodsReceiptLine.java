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

/**
 * procurement.goods_receipt_line - received_qty arrived, accepted_qty goes into stock at the order price (the rest is
 * rejected and stays outstanding on the order).
 */
@Entity
@Table(name = "goods_receipt_line", catalog = "procurement")
public class GoodsReceiptLine extends AuditableEntity {

    public static final String STOCK_REFERENCE = "GOODS_RECEIPT_LINE";

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receipt_id", nullable = false, updatable = false)
    private GoodsReceipt receipt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "po_line_id", nullable = false, updatable = false)
    private PurchaseOrderLine poLine;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_location_id", nullable = false)
    private StockLocationRef location;

    @Column(name = "received_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal receivedQty;

    @Column(name = "accepted_qty", nullable = false, precision = 18, scale = 3)
    private BigDecimal acceptedQty;

    public BigDecimal getRejectedQty() {
        return receivedQty.subtract(acceptedQty);
    }

    /** accepted quantity at the order price */
    public BigDecimal getValue() {
        return acceptedQty.multiply(poLine.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
    }

    public GoodsReceipt getReceipt() { return receipt; }
    public void setReceipt(GoodsReceipt receipt) { this.receipt = receipt; }
    public PurchaseOrderLine getPoLine() { return poLine; }
    public void setPoLine(PurchaseOrderLine poLine) { this.poLine = poLine; }
    public StockLocationRef getLocation() { return location; }
    public void setLocation(StockLocationRef location) { this.location = location; }
    public BigDecimal getReceivedQty() { return receivedQty; }
    public void setReceivedQty(BigDecimal receivedQty) { this.receivedQty = receivedQty; }
    public BigDecimal getAcceptedQty() { return acceptedQty; }
    public void setAcceptedQty(BigDecimal acceptedQty) { this.acceptedQty = acceptedQty; }
}
