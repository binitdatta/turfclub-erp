package com.rollingstone.turfclub.procurement.repository;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.PurchaseOrderLine;

import jakarta.persistence.LockModeType;

public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {

    @Query("select l from PurchaseOrderLine l join fetch l.item i join fetch i.category where l.purchaseOrder.id = :id order by l.lineNo")
    List<PurchaseOrderLine> findByOrder(@Param("id") Long poId);

    /**
     * Locks only the order lines. Never join the item here: FOR UPDATE would lock inventory.inventory_item rows, and the
     * goods receipt then waits for inventory-service, which locks the same item rows to book the stock (deadlock).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from PurchaseOrderLine l where l.purchaseOrder.id = :id order by l.lineNo")
    List<PurchaseOrderLine> lockByOrder(@Param("id") Long poId);

    @Query("select coalesce(max(cast(l.lineNo as Integer)), 0) from PurchaseOrderLine l where l.purchaseOrder.id = :id")
    int maxLineNo(@Param("id") Long poId);

    @Query("select coalesce(sum(l.orderedQty * l.unitPrice), 0) from PurchaseOrderLine l where l.purchaseOrder.id = :id")
    BigDecimal orderTotal(@Param("id") Long poId);

    /** value of what is still to be received on SENT / PART_RECEIVED orders */
    @Query("select coalesce(sum((l.orderedQty - l.receivedQty) * l.unitPrice), 0) from PurchaseOrderLine l "
            + "where l.purchaseOrder.status in ('SENT', 'PART_RECEIVED')")
    BigDecimal openValue();
}
