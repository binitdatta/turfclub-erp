package com.rollingstone.turfclub.horse.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.horse.domain.HorseOwnership;

public interface HorseOwnershipRepository extends JpaRepository<HorseOwnership, Long>, JpaSpecificationExecutor<HorseOwnership> {

    /** Shares in force on a day. */
    @Query("select o from HorseOwnership o join fetch o.owner where o.horse.id = :horseId "
            + "and o.effectiveFrom <= :day and (o.effectiveTo is null or o.effectiveTo >= :day) "
            + "order by o.ownershipPct desc, o.owner.displayName")
    List<HorseOwnership> findInForce(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    /** Full history, newest structure first. */
    @Query("select o from HorseOwnership o join fetch o.owner where o.horse.id = :horseId "
            + "order by o.effectiveFrom desc, o.ownershipPct desc, o.owner.displayName")
    List<HorseOwnership> findHistory(@Param("horseId") Long horseId);

    /** Rows still open on or after a day (to be closed by a new structure). */
    @Query("select o from HorseOwnership o where o.horse.id = :horseId and o.effectiveFrom < :day "
            + "and (o.effectiveTo is null or o.effectiveTo >= :day)")
    List<HorseOwnership> findOpenBefore(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    List<HorseOwnership> findByHorseIdAndEffectiveFrom(Long horseId, LocalDate effectiveFrom);

    @Query("select count(o) from HorseOwnership o where o.horse.id = :horseId and o.effectiveFrom > :day")
    long countStartingAfter(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    @Override
    @EntityGraph(attributePaths = {"horse", "owner"})
    List<HorseOwnership> findAll(Specification<HorseOwnership> spec, Sort sort);

    @Override
    @EntityGraph(attributePaths = {"horse", "owner"})
    Page<HorseOwnership> findAll(Specification<HorseOwnership> spec, Pageable pageable);
}
