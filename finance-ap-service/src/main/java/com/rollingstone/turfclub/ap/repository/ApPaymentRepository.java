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

import com.rollingstone.turfclub.ap.domain.ApPayment;

public interface ApPaymentRepository extends JpaRepository<ApPayment, Long>, JpaSpecificationExecutor<ApPayment> {

    @Query("select p from ApPayment p left join fetch p.bankAccount where p.invoice.id = :id order by p.id")
    List<ApPayment> findByInvoice(@Param("id") Long invoiceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ApPayment p where p.id = :id")
    Optional<ApPayment> lockById(@Param("id") Long id);

    /** PENDING + EXECUTED - what is committed against the invoice. */
    @Query("select coalesce(sum(p.amount), 0) from ApPayment p where p.invoice.id = :id and p.status <> 'REVERSED'")
    BigDecimal committed(@Param("id") Long invoiceId);

    @Query("select coalesce(sum(p.amount), 0) from ApPayment p where p.invoice.id = :id and p.status = 'EXECUTED'")
    BigDecimal executed(@Param("id") Long invoiceId);

    @Query("select count(p) from ApPayment p where p.status = 'PENDING'")
    long countPending();

    @Query("select coalesce(sum(p.amount), 0) from ApPayment p where p.status = 'EXECUTED' and p.paidOn >= :from")
    BigDecimal paidSince(@Param("from") LocalDate from);

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.supplier", "invoice.supplier.party", "bankAccount"})
    Page<ApPayment> findAll(Specification<ApPayment> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.supplier", "invoice.supplier.party", "bankAccount"})
    List<ApPayment> findAll(Specification<ApPayment> spec, Sort sort);
}
