package com.rollingstone.turfclub.wagering.repository;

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

import com.rollingstone.turfclub.wagering.domain.BettingPool;

import jakarta.persistence.LockModeType;

public interface BettingPoolRepository extends JpaRepository<BettingPool, Long>, JpaSpecificationExecutor<BettingPool> {

    @Query("select p from BettingPool p join fetch p.race r join fetch r.meeting m join fetch m.venue where p.id = :id")
    Optional<BettingPool> findWithRace(@Param("id") Long id);

    /** SELECT ... FOR UPDATE - serialises sales against close / void / settle of the pool. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from BettingPool p join fetch p.race r join fetch r.meeting m join fetch m.venue where p.id = :id")
    Optional<BettingPool> lockById(@Param("id") Long id);

    @Query("select p from BettingPool p join fetch p.race r join fetch r.meeting m join fetch m.venue "
            + "where r.id = :raceId order by p.id")
    List<BettingPool> findByRace(@Param("raceId") Long raceId);

    @Query("select p from BettingPool p where p.race.id = :raceId and p.betType = :betType")
    Optional<BettingPool> findByRaceAndType(@Param("raceId") Long raceId, @Param("betType") String betType);

    /** Pools still taking (or holding) bets - the auto-close job checks their race. */
    @Query("select p from BettingPool p join fetch p.race r join fetch r.meeting m join fetch m.venue "
            + "where p.status in ('OPEN', 'SUSPENDED')")
    List<BettingPool> findTakingBets();

    @Query("select count(p) from BettingPool p where p.status = :status")
    long countByStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"race", "race.meeting"})
    Page<BettingPool> findAll(Specification<BettingPool> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"race", "race.meeting"})
    List<BettingPool> findAll(Specification<BettingPool> spec, Sort sort);
}
