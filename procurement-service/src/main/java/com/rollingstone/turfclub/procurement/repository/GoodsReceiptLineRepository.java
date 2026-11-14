package com.rollingstone.turfclub.procurement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.GoodsReceiptLine;

public interface GoodsReceiptLineRepository extends JpaRepository<GoodsReceiptLine, Long> {

    @Query("select l from GoodsReceiptLine l join fetch l.poLine p join fetch p.item i join fetch i.category "
            + "join fetch l.location loc join fetch loc.venue where l.receipt.id = :id order by p.lineNo, l.id")
    List<GoodsReceiptLine> findByReceipt(@Param("id") Long receiptId);
}
