package com.rollingstone.turfclub.ap.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import com.rollingstone.turfclub.ap.domain.PurchaseOrderLineRef;

public interface PurchaseOrderLineRefRepository extends JpaRepository<PurchaseOrderLineRef, Long> {

    @Query("select l from ApPurchaseOrderLineRef l join fetch l.item where l.purchaseOrder.id = :poId order by l.lineNo")
    List<PurchaseOrderLineRef> findByOrder(@Param("poId") Long poId);
}
