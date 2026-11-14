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

import com.rollingstone.turfclub.prizes.domain.TicketPayout;

import jakarta.persistence.LockModeType;

public interface TicketPayoutRepository extends JpaRepository<TicketPayout, Long>, JpaSpecificationExecutor<TicketPayout> {

    @Query("select p from TicketPayout p join fetch p.ticket t join fetch t.pool pool join fetch pool.race r join fetch r.meeting m "
            + "join fetch m.venue left join fetch p.beneficiary where p.id = :id")
    Optional<TicketPayout> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from TicketPayout p join fetch p.ticket t join fetch t.pool pool join fetch pool.race r join fetch r.meeting m "
            + "join fetch m.venue left join fetch p.beneficiary where p.id = :id")
    Optional<TicketPayout> lockById(@Param("id") Long id);

    @Query("select p from TicketPayout p join fetch p.ticket t join fetch t.pool pool left join fetch p.beneficiary "
            + "where pool.race.id = :raceId order by p.id")
    List<TicketPayout> findByRace(@Param("raceId") Long raceId);

    @Query("select p from TicketPayout p join fetch p.ticket t left join fetch p.beneficiary where t.id = :ticketId")
    Optional<TicketPayout> findByTicket(@Param("ticketId") Long ticketId);

    @Query("select count(p) from TicketPayout p where p.status = :status")
    long countByStatus(@Param("status") String status);

    @Override
    @EntityGraph(attributePaths = {"ticket", "ticket.pool", "ticket.pool.race", "ticket.pool.race.meeting", "beneficiary"})
    Page<TicketPayout> findAll(Specification<TicketPayout> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"ticket", "ticket.pool", "ticket.pool.race", "ticket.pool.race.meeting", "beneficiary"})
    List<TicketPayout> findAll(Specification<TicketPayout> spec, Sort sort);
}
