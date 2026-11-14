package com.rollingstone.turfclub.ar.repository;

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

import com.rollingstone.turfclub.ar.domain.ArInvoice;

public interface ArInvoiceRepository extends JpaRepository<ArInvoice, Long>, JpaSpecificationExecutor<ArInvoice> {

    @Query("select i from ArInvoice i join fetch i.customer left join fetch i.receivableAccount where i.id = :id")
    Optional<ArInvoice> findDetailed(@Param("id") Long id);

    /** Locks only the invoice row. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ArInvoice i where i.id = :id")
    Optional<ArInvoice> lockById(@Param("id") Long id);

    @Query("select i from ArInvoice i where i.entityId = :entityId and i.sourceModule = :module and i.sourceReference = :ref")
    Optional<ArInvoice> findBySource(@Param("entityId") Long entityId, @Param("module") String module, @Param("ref") String ref);

    @Query("select count(i) from ArInvoice i where i.status = :status")
    long countStatus(@Param("status") String status);

    @Query("select i from ArInvoice i join fetch i.customer left join fetch i.receivableAccount "
            + "where i.status in ('POSTED', 'PART_PAID') order by i.dueDate, i.id")
    List<ArInvoice> findOpen();

    @Query("select i from ArInvoice i join fetch i.customer where i.customer.id = :partyId and i.status in ('POSTED', 'PART_PAID') "
            + "order by i.dueDate, i.id")
    List<ArInvoice> findOpenOfCustomer(@Param("partyId") Long partyId);

    @Override
    @EntityGraph(attributePaths = {"customer", "receivableAccount"})
    Page<ArInvoice> findAll(Specification<ArInvoice> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"customer", "receivableAccount"})
    List<ArInvoice> findAll(Specification<ArInvoice> spec, Sort sort);
}
