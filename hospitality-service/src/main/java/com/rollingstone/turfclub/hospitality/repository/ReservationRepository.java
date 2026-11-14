package com.rollingstone.turfclub.hospitality.repository;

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

import com.rollingstone.turfclub.hospitality.domain.Reservation;

import jakarta.persistence.LockModeType;

public interface ReservationRepository extends JpaRepository<Reservation, Long>, JpaSpecificationExecutor<Reservation> {

    @Query("select r from Reservation r join fetch r.outlet o join fetch o.venue left join fetch r.table "
            + "left join fetch r.member m left join fetch m.party left join fetch r.guest where r.id = :id")
    Optional<Reservation> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r join fetch r.outlet o join fetch o.venue left join fetch r.table "
            + "left join fetch r.member m left join fetch m.party left join fetch r.guest where r.id = :id")
    Optional<Reservation> lockById(@Param("id") Long id);

    /** Reservations of the outlet holding a table / seats in the window (HELD, CONFIRMED, SEATED). */
    @Query("select r from Reservation r left join fetch r.table where r.outlet.id = :outletId "
            + "and r.status in ('HELD', 'CONFIRMED', 'SEATED') and r.reservationStart < :end and r.reservationEnd > :start "
            + "and (:excludeId is null or r.id <> :excludeId)")
    List<Reservation> findOverlapping(@Param("outletId") Long outletId, @Param("start") LocalDateTime start,
                                      @Param("end") LocalDateTime end, @Param("excludeId") Long excludeId);

    @Query("select r from Reservation r join fetch r.outlet left join fetch r.table left join fetch r.member m "
            + "left join fetch m.party left join fetch r.guest where r.reservationStart >= :from and r.reservationStart < :to "
            + "order by r.reservationStart")
    List<Reservation> findBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("select r from Reservation r join fetch r.outlet left join fetch r.table where r.member.id = :memberId "
            + "order by r.reservationStart desc")
    List<Reservation> findByMember(@Param("memberId") Long memberId);

    @Override
    @EntityGraph(attributePaths = {"outlet", "table", "member", "member.party", "guest"})
    Page<Reservation> findAll(Specification<Reservation> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"outlet", "table", "member", "member.party", "guest"})
    List<Reservation> findAll(Specification<Reservation> spec, Sort sort);
}
