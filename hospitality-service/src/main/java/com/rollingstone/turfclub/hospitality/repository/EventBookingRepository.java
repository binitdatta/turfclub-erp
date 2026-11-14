package com.rollingstone.turfclub.hospitality.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.EventBooking;

import jakarta.persistence.LockModeType;

public interface EventBookingRepository extends JpaRepository<EventBooking, Long> {

    @Query("select b from EventBooking b left join fetch b.member m left join fetch m.party left join fetch b.party "
            + "where b.event.id = :eventId order by b.id")
    List<EventBooking> findByEvent(@Param("eventId") Long eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from EventBooking b join fetch b.event e join fetch e.outlet o join fetch o.venue left join fetch b.member m "
            + "left join fetch m.party left join fetch b.party where b.id = :id")
    Optional<EventBooking> lockById(@Param("id") Long id);

    @Query("select coalesce(sum(b.attendees), 0) from EventBooking b where b.event.id = :eventId and b.status <> 'CANCELLED'")
    long booked(@Param("eventId") Long eventId);

    /** [eventId, places] for a set of events. */
    @Query("select b.event.id, coalesce(sum(b.attendees), 0) from EventBooking b where b.event.id in :eventIds "
            + "and b.status <> 'CANCELLED' group by b.event.id")
    List<Object[]> bookedByEvent(@Param("eventIds") List<Long> eventIds);

    @Query("select b from EventBooking b join fetch b.event e join fetch e.outlet where b.member.id = :memberId order by e.startAt desc")
    List<EventBooking> findByMember(@Param("memberId") Long memberId);
}
