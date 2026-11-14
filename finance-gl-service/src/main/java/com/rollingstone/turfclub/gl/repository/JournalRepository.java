package com.rollingstone.turfclub.gl.repository;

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
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.gl.domain.Journal;

public interface JournalRepository extends JpaRepository<Journal, Long>, JpaSpecificationExecutor<Journal> {

    @Override
    @EntityGraph(attributePaths = {"entity", "period"})
    Page<Journal> findAll(Specification<Journal> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"entity", "period"})
    List<Journal> findAll(Specification<Journal> spec, Sort sort);

    /** Header + lines + accounts in one query for the journal page. */
    @Query("select distinct j from Journal j join fetch j.entity join fetch j.period "
            + "left join fetch j.lines l left join fetch l.account where j.id = :id")
    Optional<Journal> findWithDetails(@Param("id") Long id);

    @Query("select j from Journal j where j.entity.id = :entityId and j.sourceModule = :module "
            + "and j.sourceReference = :reference")
    Optional<Journal> findBySource(@Param("entityId") Long entityId, @Param("module") String module,
                                   @Param("reference") String reference);

    @Query("select j from Journal j where j.reversalOf.id = :id")
    Optional<Journal> findReversalOf(@Param("id") Long id);

    @Query("select count(j) from Journal j where j.period.id = :periodId and j.status = 'DRAFT'")
    long countDraftsInPeriod(@Param("periodId") Long periodId);

    @Query("select count(j) from Journal j where j.period.id = :periodId")
    long countInPeriod(@Param("periodId") Long periodId);

    @Query("select count(j) from Journal j where j.status = 'DRAFT'")
    long countDrafts();

    @Query("select count(j) from Journal j where j.status in ('POSTED','REVERSED') and j.journalDate between :from and :to")
    long countPostedBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select distinct j.currency from Journal j where j.entity.id = :entityId order by j.currency")
    List<String> findCurrencies(@Param("entityId") Long entityId);
}
