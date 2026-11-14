package com.rollingstone.turfclub.wagering.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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

import com.rollingstone.turfclub.wagering.domain.WagerTicket;

import jakarta.persistence.LockModeType;

public interface WagerTicketRepository extends JpaRepository<WagerTicket, Long>, JpaSpecificationExecutor<WagerTicket> {

    @Query("select t from WagerTicket t join fetch t.pool p join fetch p.race r join fetch r.meeting left join fetch t.purchaser "
            + "where t.id = :id")
    Optional<WagerTicket> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from WagerTicket t join fetch t.pool p join fetch p.race r join fetch r.meeting m join fetch m.venue where t.id = :id")
    Optional<WagerTicket> lockById(@Param("id") Long id);

    @Query("select t from WagerTicket t join fetch t.pool p join fetch p.race r join fetch r.meeting where t.idempotencyKey = :key")
    Optional<WagerTicket> findByIdempotencyKey(@Param("key") String key);

    @Query("select t from WagerTicket t left join fetch t.purchaser where t.pool.id = :poolId order by t.id")
    List<WagerTicket> findByPool(@Param("poolId") Long poolId);

    @Query("select t from WagerTicket t where t.pool.id = :poolId and t.status = :status order by t.id")
    List<WagerTicket> findByPoolAndStatus(@Param("poolId") Long poolId, @Param("status") String status);

    @Query("select t from WagerTicket t join fetch t.pool p join fetch p.race r join fetch r.meeting left join fetch t.purchaser "
            + "where r.id = :raceId and t.status in ('WON', 'PAID') order by t.id")
    List<WagerTicket> findWinnersOfRace(@Param("raceId") Long raceId);

    @Query("select count(t) from WagerTicket t where t.pool.id = :poolId")
    long countByPool(@Param("poolId") Long poolId);

    @Query("select coalesce(sum(t.stakeAmount), 0) from WagerTicket t where t.pool.id = :poolId and t.status <> 'VOID'")
    BigDecimal handleOfPool(@Param("poolId") Long poolId);

    /** [poolId, tickets, handle] for the pools of a race. */
    @Query("select t.pool.id, count(t), coalesce(sum(t.stakeAmount), 0) from WagerTicket t where t.pool.race.id = :raceId "
            + "and t.status <> 'VOID' group by t.pool.id")
    List<Object[]> totalsByPool(@Param("raceId") Long raceId);

    /** [raceId, tickets, handle] for a set of races. */
    @Query("select t.pool.race.id, count(t), coalesce(sum(t.stakeAmount), 0) from WagerTicket t where t.pool.race.id in :raceIds "
            + "and t.status <> 'VOID' group by t.pool.race.id")
    List<Object[]> totalsByRace(@Param("raceIds") List<Long> raceIds);

    @Query("select count(t) from WagerTicket t where t.soldAt >= :since")
    long countSoldSince(@Param("since") LocalDateTime since);

    @Query("select coalesce(sum(t.stakeAmount), 0) from WagerTicket t where t.soldAt >= :since and t.status <> 'VOID'")
    BigDecimal handleSince(@Param("since") LocalDateTime since);

    @Query("select count(t) from WagerTicket t where t.status = :status")
    long countByStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"pool", "pool.race", "pool.race.meeting", "purchaser"})
    Page<WagerTicket> findAll(Specification<WagerTicket> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"pool", "pool.race", "pool.race.meeting", "purchaser"})
    List<WagerTicket> findAll(Specification<WagerTicket> spec, Sort sort);
}
