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

import com.rollingstone.turfclub.ap.domain.PurchaseOrderRef;

public interface PurchaseOrderRefRepository extends JpaRepository<PurchaseOrderRef, Long> {

    @Query("select o from ApPurchaseOrderRef o join fetch o.supplier s join fetch s.party "
            + "where o.status in ('SENT', 'PART_RECEIVED', 'RECEIVED') order by o.poNumber desc")
    List<PurchaseOrderRef> findInvoiceable();

    @Query("select o from ApPurchaseOrderRef o join fetch o.supplier s join fetch s.party where o.id = :id")
    Optional<PurchaseOrderRef> findWithSupplier(@Param("id") Long id);
}
