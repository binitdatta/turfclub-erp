package com.rollingstone.turfclub.racing.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.racing.domain.Race;

import jakarta.persistence.LockModeType;

public interface RaceRepository extends JpaRepository<Race, Long> {

    @Query("select r from Race r join fetch r.meeting m join fetch m.venue where r.id = :id")
    Optional<Race> findWithMeeting(@Param("id") Long id);

    /** SELECT ... FOR UPDATE on the race - serialises entries (saddlecloth numbers, field size) and status changes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Race r join fetch r.meeting m join fetch m.venue where r.id = :id")
    Optional<Race> lockById(@Param("id") Long id);

    @Query("select r from Race r where r.meeting.id = :meetingId order by r.raceNo")
    List<Race> findByMeeting(@Param("meetingId") Long meetingId);

    @Query("select coalesce(max(r.raceNo), 0) from Race r where r.meeting.id = :meetingId")
    int maxRaceNo(@Param("meetingId") Long meetingId);

    @Query("select count(r) from Race r where r.meeting.id = :meetingId and r.scheduledStart = :start "
            + "and r.status <> 'CANCELLED' and (:excludeId is null or r.id <> :excludeId)")
    long countSameStart(@Param("meetingId") Long meetingId, @Param("start") LocalDateTime start, @Param("excludeId") Long excludeId);

    @Query("select r from Race r join fetch r.meeting m join fetch m.venue where m.meetingDate = :day "
            + "and r.status <> 'CANCELLED' order by r.scheduledStart")
    List<Race> findOnDay(@Param("day") LocalDate day);

    @Query("select r from Race r join fetch r.meeting m join fetch m.venue where r.status = :status order by r.scheduledStart")
    List<Race> findByStatus(@Param("status") String status);

    @Query("select count(r) from Race r where r.status = :status")
    long countByStatus(@Param("status") String status);
}
