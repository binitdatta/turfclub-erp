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

import com.rollingstone.turfclub.ar.domain.ArReceipt;

public interface ArReceiptRepository extends JpaRepository<ArReceipt, Long>, JpaSpecificationExecutor<ArReceipt> {

    @Query("select r from ArReceipt r left join fetch r.bankAccount where r.invoice.id = :id order by r.id")
    List<ArReceipt> findByInvoice(@Param("id") Long invoiceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ArReceipt r where r.id = :id")
    Optional<ArReceipt> lockById(@Param("id") Long id);

    /** PENDING + CLEARED - what is committed against the invoice. */
    @Query("select coalesce(sum(r.amount), 0) from ArReceipt r where r.invoice.id = :id and r.status <> 'REVERSED'")
    BigDecimal committed(@Param("id") Long invoiceId);

    @Query("select coalesce(sum(r.amount), 0) from ArReceipt r where r.invoice.id = :id and r.status = 'CLEARED'")
    BigDecimal cleared(@Param("id") Long invoiceId);

    @Query("select count(r) from ArReceipt r where r.status = 'PENDING'")
    long countPending();

    @Query("select coalesce(sum(r.amount), 0) from ArReceipt r where r.status = 'CLEARED' and r.receivedOn >= :from")
    BigDecimal receivedSince(@Param("from") LocalDate from);

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.customer", "bankAccount"})
    Page<ArReceipt> findAll(Specification<ArReceipt> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"invoice", "invoice.customer", "bankAccount"})
    List<ArReceipt> findAll(Specification<ArReceipt> spec, Sort sort);
}
