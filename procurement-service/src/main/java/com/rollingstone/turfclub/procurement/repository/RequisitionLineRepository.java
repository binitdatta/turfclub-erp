package com.rollingstone.turfclub.procurement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.RequisitionLine;

public interface RequisitionLineRepository extends JpaRepository<RequisitionLine, Long> {

    @Query("select l from RequisitionLine l join fetch l.item i join fetch i.category where l.requisition.id = :id order by l.lineNo")
    List<RequisitionLine> findByRequisition(@Param("id") Long requisitionId);

    @Query("select coalesce(max(cast(l.lineNo as Integer)), 0) from RequisitionLine l where l.requisition.id = :id")
    int maxLineNo(@Param("id") Long requisitionId);
}
