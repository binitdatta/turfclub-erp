package com.rollingstone.turfclub.prizes.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.lookup.RaceResultRef;

/** Read-only race lookups (racing_operations is owned by racing-operations-service). */
public interface PrizesRaceRepository extends Repository<RaceRef, Long> {

    @Query("select r from RaceRef r join fetch r.meeting m join fetch m.venue where r.id = :id")
    Optional<RaceRef> findRace(@Param("id") Long id);

    @Query("select r from RaceRef r join fetch r.meeting m join fetch m.venue where m.meetingDate >= :from "
            + "and m.meetingDate <= :to order by m.meetingDate, r.scheduledStart")
    List<RaceRef> findBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The certified result row of a runner (prize_award.result_id points at it). */
    @Query("select rr from RaceResultRef rr join fetch rr.entry e where e.id = :entryId and rr.officialAt is not null")
    Optional<RaceResultRef> findOfficialResult(@Param("entryId") Long entryId);
}
