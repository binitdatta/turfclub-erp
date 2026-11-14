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

import com.rollingstone.turfclub.ap.domain.ApInvoice;

public interface ApInvoiceRepository extends JpaRepository<ApInvoice, Long>, JpaSpecificationExecutor<ApInvoice> {

    @Query("select i from ApInvoice i join fetch i.supplier s join fetch s.party left join fetch i.purchaseOrder where i.id = :id")
    Optional<ApInvoice> findDetailed(@Param("id") Long id);

    /** Locks only the invoice row. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ApInvoice i where i.id = :id")
    Optional<ApInvoice> lockById(@Param("id") Long id);

    @Query("select count(i) from ApInvoice i where i.entityId = :entityId and i.supplier.id = :supplierId "
            + "and i.invoiceNumber = :number and (:excludeId is null or i.id <> :excludeId)")
    long countNumber(@Param("entityId") Long entityId, @Param("supplierId") Long supplierId, @Param("number") String number,
                     @Param("excludeId") Long excludeId);

    @Query("select count(i) from ApInvoice i where i.status = :status")
    long countStatus(@Param("status") String status);

    /** POSTED / PART_PAID invoices (ageing, payment runs). */
    @Query("select i from ApInvoice i join fetch i.supplier s join fetch s.party where i.status in ('POSTED', 'PART_PAID') "
            + "order by i.dueDate, i.id")
    List<ApInvoice> findOpen();

    @Query("select i from ApInvoice i join fetch i.supplier s join fetch s.party where i.status in ('POSTED', 'PART_PAID') "
            + "and i.dueDate <= :dueBy order by i.dueDate, i.id")
    List<ApInvoice> findDue(@Param("dueBy") LocalDate dueBy);

    @Query("select i from ApInvoice i join fetch i.supplier s join fetch s.party where i.purchaseOrder.id = :poId order by i.id")
    List<ApInvoice> findByOrder(@Param("poId") Long poId);

    @Override
    @EntityGraph(attributePaths = {"supplier", "supplier.party", "purchaseOrder"})
    Page<ApInvoice> findAll(Specification<ApInvoice> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"supplier", "supplier.party", "purchaseOrder"})
    List<ApInvoice> findAll(Specification<ApInvoice> spec, Sort sort);
}
