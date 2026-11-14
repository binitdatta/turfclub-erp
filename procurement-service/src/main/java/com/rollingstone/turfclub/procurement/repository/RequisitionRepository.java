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

import com.rollingstone.turfclub.procurement.domain.PurchaseRequisition;

import jakarta.persistence.LockModeType;

public interface RequisitionRepository extends JpaRepository<PurchaseRequisition, Long>, JpaSpecificationExecutor<PurchaseRequisition> {

    @Query("select r from PurchaseRequisition r join fetch r.requester where r.id = :id")
    Optional<PurchaseRequisition> findDetailed(@Param("id") Long id);

    /** Locks only the requisition row. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PurchaseRequisition r where r.id = :id")
    Optional<PurchaseRequisition> lockById(@Param("id") Long id);

    @Query("select count(r) from PurchaseRequisition r where r.status = :status")
    long countStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"requester"})
    Page<PurchaseRequisition> findAll(Specification<PurchaseRequisition> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"requester"})
    List<PurchaseRequisition> findAll(Specification<PurchaseRequisition> spec, Sort sort);
}
