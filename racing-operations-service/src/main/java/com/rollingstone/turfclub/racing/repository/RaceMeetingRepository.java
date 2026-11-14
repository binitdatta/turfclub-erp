package com.rollingstone.turfclub.racing.repository;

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

import com.rollingstone.turfclub.racing.domain.RaceMeeting;

import jakarta.persistence.LockModeType;

public interface RaceMeetingRepository extends JpaRepository<RaceMeeting, Long>, JpaSpecificationExecutor<RaceMeeting> {

    @Query("select m from RaceMeeting m join fetch m.venue where m.id = :id")
    Optional<RaceMeeting> findWithVenue(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from RaceMeeting m join fetch m.venue where m.id = :id")
    Optional<RaceMeeting> lockById(@Param("id") Long id);

    @Query("select m from RaceMeeting m join fetch m.venue where m.meetingDate >= :from and m.meetingDate <= :to "
            + "order by m.meetingDate, m.meetingCode")
    List<RaceMeeting> findBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select count(m) from RaceMeeting m where m.venue.id = :venueId and m.meetingDate = :day and m.status <> 'CANCELLED'")
    long countLive(@Param("venueId") Long venueId, @Param("day") LocalDate day);

    @Override
    @EntityGraph(attributePaths = {"venue"})
    Page<RaceMeeting> findAll(Specification<RaceMeeting> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"venue"})
    List<RaceMeeting> findAll(Specification<RaceMeeting> spec, Sort sort);
}
