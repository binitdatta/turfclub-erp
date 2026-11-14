package com.rollingstone.turfclub.wagering.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.common.lookup.RaceEntryRef;
import com.rollingstone.turfclub.common.lookup.RaceRef;

/** Read-only race lookups (racing_operations is owned by racing-operations-service). */
public interface WageringRaceRepository extends Repository<RaceRef, Long> {

    @Query("select r from RaceRef r join fetch r.meeting m join fetch m.venue where r.id = :id")
    Optional<RaceRef> findRace(@Param("id") Long id);

    @Query("select r from RaceRef r join fetch r.meeting m join fetch m.venue where m.meetingDate >= :from "
            + "and m.meetingDate <= :to order by m.meetingDate, r.scheduledStart")
    List<RaceRef> findBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select e from RaceEntryRef e left join fetch e.horse left join fetch e.jockey where e.race.id = :raceId "
            + "order by e.saddleclothNo, e.id")
    List<RaceEntryRef> findEntries(@Param("raceId") Long raceId);
}
