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

import com.rollingstone.turfclub.ar.domain.ArInvoiceLine;

public interface ArInvoiceLineRepository extends JpaRepository<ArInvoiceLine, Long> {

    @Query("select l from ArInvoiceLine l join fetch l.account where l.invoice.id = :id order by l.lineNo")
    List<ArInvoiceLine> findByInvoice(@Param("id") Long invoiceId);

    @Query("select coalesce(max(cast(l.lineNo as Integer)), 0) from ArInvoiceLine l where l.invoice.id = :id")
    int maxLineNo(@Param("id") Long invoiceId);

    @Query("select coalesce(sum(l.amount + l.taxAmount), 0) from ArInvoiceLine l where l.invoice.id = :id")
    BigDecimal total(@Param("id") Long invoiceId);
}
