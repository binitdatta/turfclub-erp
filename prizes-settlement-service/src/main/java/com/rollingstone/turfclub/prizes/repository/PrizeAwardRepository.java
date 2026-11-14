package com.rollingstone.turfclub.prizes.repository;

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

import com.rollingstone.turfclub.prizes.domain.PrizeAward;

import jakarta.persistence.LockModeType;

public interface PrizeAwardRepository extends JpaRepository<PrizeAward, Long>, JpaSpecificationExecutor<PrizeAward> {

    @Query("select a from PrizeAward a join fetch a.result r join fetch r.entry e join fetch e.horse join fetch e.race race "
            + "join fetch race.meeting m join fetch m.venue join fetch a.beneficiary where race.id = :raceId "
            + "order by r.finishPosition, e.id, a.awardType, a.id")
    List<PrizeAward> findByRace(@Param("raceId") Long raceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PrizeAward a join fetch a.result r join fetch r.entry e join fetch e.horse join fetch e.race race "
            + "join fetch race.meeting m join fetch m.venue join fetch a.beneficiary where a.id = :id")
    Optional<PrizeAward> lockById(@Param("id") Long id);

    @Query("select a from PrizeAward a join fetch a.result r join fetch r.entry e join fetch e.horse join fetch e.race race "
            + "join fetch race.meeting m join fetch a.beneficiary where a.beneficiary.id = :partyId order by a.id desc")
    List<PrizeAward> findByBeneficiary(@Param("partyId") Long partyId);

    @Query("select count(a) from PrizeAward a where a.status = :status")
    long countByStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"result", "result.entry", "result.entry.horse", "result.entry.race", "result.entry.race.meeting", "beneficiary"})
    Page<PrizeAward> findAll(Specification<PrizeAward> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"result", "result.entry", "result.entry.horse", "result.entry.race", "result.entry.race.meeting", "beneficiary"})
    List<PrizeAward> findAll(Specification<PrizeAward> spec, Sort sort);
}
