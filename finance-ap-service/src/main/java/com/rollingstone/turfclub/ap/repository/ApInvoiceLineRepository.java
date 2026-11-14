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

import com.rollingstone.turfclub.ap.domain.ApInvoiceLine;

public interface ApInvoiceLineRepository extends JpaRepository<ApInvoiceLine, Long> {

    @Query("select l from ApInvoiceLine l join fetch l.account left join fetch l.poLine p left join fetch p.item "
            + "where l.invoice.id = :id order by l.lineNo")
    List<ApInvoiceLine> findByInvoice(@Param("id") Long invoiceId);

    @Query("select coalesce(max(cast(l.lineNo as Integer)), 0) from ApInvoiceLine l where l.invoice.id = :id")
    int maxLineNo(@Param("id") Long invoiceId);

    /** Amount already invoiced on a PO line by other approved / posted / paid invoices. */
    @Query("select coalesce(sum(l.amount), 0) from ApInvoiceLine l where l.poLine.id = :poLineId and l.invoice.id <> :invoiceId "
            + "and l.invoice.status in ('APPROVED', 'POSTED', 'PART_PAID', 'PAID')")
    BigDecimal invoicedElsewhere(@Param("poLineId") Long poLineId, @Param("invoiceId") Long invoiceId);
}
