package com.rollingstone.turfclub.procurement.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** procurement.purchase_requisition_line (Stage 7) - changeable only while the requisition is DRAFT (trigger). */
@Entity
@Table(name = "purchase_requisition_line", catalog = "procurement")
public class RequisitionLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requisition_id", nullable = false, updatable = false)
    private PurchaseRequisition requisition;

    @Column(name = "line_no", nullable = false, updatable = false)
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private InventoryItemRef item;

    @Column(name = "quantity", nullable = false, precision = 18, scale = 3)
    private BigDecimal quantity;

    @Column(name = "estimated_unit_cost", nullable = false, precision = 18, scale = 4)
    private BigDecimal estimatedUnitCost = BigDecimal.ZERO;

    @Column(name = "needed_by")
    private LocalDate neededBy;

    public BigDecimal getEstimatedTotal() {
        return quantity.multiply(estimatedUnitCost).setScale(2, RoundingMode.HALF_UP);
    }

    public PurchaseRequisition getRequisition() { return requisition; }
    public void setRequisition(PurchaseRequisition requisition) { this.requisition = requisition; }
    public Short getLineNo() { return lineNo; }
    public void setLineNo(Short lineNo) { this.lineNo = lineNo; }
    public InventoryItemRef getItem() { return item; }
    public void setItem(InventoryItemRef item) { this.item = item; }
    public BigDecimal getQuantity() { return quantity; }
    public void setQuantity(BigDecimal quantity) { this.quantity = quantity; }
    public BigDecimal getEstimatedUnitCost() { return estimatedUnitCost; }
    public void setEstimatedUnitCost(BigDecimal estimatedUnitCost) { this.estimatedUnitCost = estimatedUnitCost; }
    public LocalDate getNeededBy() { return neededBy; }
    public void setNeededBy(LocalDate neededBy) { this.neededBy = neededBy; }
}
