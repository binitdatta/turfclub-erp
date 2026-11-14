package com.rollingstone.turfclub.procurement.repository;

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

import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;

import jakarta.persistence.LockModeType;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>, JpaSpecificationExecutor<PurchaseOrder> {

    @Query("select o from PurchaseOrder o join fetch o.supplier s join fetch s.party left join fetch o.requisition where o.id = :id")
    Optional<PurchaseOrder> findDetailed(@Param("id") Long id);

    /** Locks only the order row. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.id = :id")
    Optional<PurchaseOrder> lockById(@Param("id") Long id);

    @Query("select o from PurchaseOrder o join fetch o.supplier s join fetch s.party where o.status in ('SENT', 'PART_RECEIVED') "
            + "order by o.orderedOn, o.id")
    List<PurchaseOrder> findOpen();

    @Query("select o from PurchaseOrder o join fetch o.supplier s join fetch s.party where o.requisition.id = :id order by o.id")
    List<PurchaseOrder> findByRequisition(@Param("id") Long requisitionId);

    @Query("select count(o) from PurchaseOrder o where o.status = :status")
    long countStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"supplier", "supplier.party"})
    Page<PurchaseOrder> findAll(Specification<PurchaseOrder> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"supplier", "supplier.party"})
    List<PurchaseOrder> findAll(Specification<PurchaseOrder> spec, Sort sort);
}
