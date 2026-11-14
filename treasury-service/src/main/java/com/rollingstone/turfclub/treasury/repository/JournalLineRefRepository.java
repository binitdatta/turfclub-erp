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

import com.rollingstone.turfclub.treasury.domain.JournalLineRef;

public interface JournalLineRefRepository extends JpaRepository<JournalLineRef, Long> {

    /** Posted lines on the bank's GL account in a date window that no reconciliation has used yet. */
    @Query("select l from TrJournalLineRef l join fetch l.journal j where l.account.id = :glId and j.status in ('POSTED', 'REVERSED') "
            + "and j.journalDate between :from and :to and not exists (select 1 from ReconciliationLine r where r.journalLine = l) "
            + "order by j.journalDate, l.id")
    List<JournalLineRef> findUnreconciled(@Param("glId") Long glAccountId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select l from TrJournalLineRef l join fetch l.journal j where l.id = :id")
    Optional<JournalLineRef> findDetailed(@Param("id") Long id);
}
