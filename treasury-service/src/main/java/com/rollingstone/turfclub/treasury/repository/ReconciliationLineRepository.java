package com.rollingstone.turfclub.treasury.repository;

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

import com.rollingstone.turfclub.treasury.domain.ReconciliationLine;

public interface ReconciliationLineRepository extends JpaRepository<ReconciliationLine, Long> {

    @Query("select l from ReconciliationLine l join fetch l.transaction t left join fetch l.journalLine jl left join fetch jl.journal "
            + "where l.reconciliation.id = :id order by t.valueDate, t.id")
    List<ReconciliationLine> findByReconciliation(@Param("id") Long reconciliationId);

    @Query("select coalesce(sum(l.matchedAmount), 0) from ReconciliationLine l where l.reconciliation.id = :id")
    BigDecimal sumMatched(@Param("id") Long reconciliationId);
}
