package com.rollingstone.turfclub.racing.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.racing.domain.RaceEntry;

public interface RaceEntryRepository extends JpaRepository<RaceEntry, Long> {

    @Query("select e from RaceEntry e join fetch e.race r join fetch r.meeting m join fetch m.venue join fetch e.horse "
            + "left join fetch e.jockey left join fetch e.trainer where e.id = :id")
    Optional<RaceEntry> findWithRelations(@Param("id") Long id);

    /** Runners of one race, live ones first, by saddlecloth. */
    @Query("select e from RaceEntry e join fetch e.horse left join fetch e.jockey left join fetch e.trainer "
            + "where e.race.id = :raceId order by case when e.status = 'SCRATCHED' then 1 else 0 end, e.saddleclothNo")
    List<RaceEntry> findByRace(@Param("raceId") Long raceId);

    /** Runners of several races (race card of a meeting). */
    @Query("select e from RaceEntry e join fetch e.race join fetch e.horse left join fetch e.jockey left join fetch e.trainer "
            + "where e.race.id in :raceIds order by e.race.raceNo, case when e.status = 'SCRATCHED' then 1 else 0 end, e.saddleclothNo")
    List<RaceEntry> findByRaces(@Param("raceIds") Collection<Long> raceIds);

    @Query("select coalesce(max(e.saddleclothNo), 0) from RaceEntry e where e.race.id = :raceId")
    int maxSaddlecloth(@Param("raceId") Long raceId);

    @Query("select count(e) from RaceEntry e where e.race.id = :raceId and e.status <> 'SCRATCHED'")
    long countLive(@Param("raceId") Long raceId);

    @Query("select count(e) from RaceEntry e where e.race.id = :raceId and e.horse.id = :horseId and e.status <> 'SCRATCHED'")
    long countLiveForHorse(@Param("raceId") Long raceId, @Param("horseId") Long horseId);

    /** The jockey's other live rides on a race day (double-booking check). */
    @Query("select e from RaceEntry e join fetch e.race r join fetch r.meeting m join fetch e.horse "
            + "where e.jockey.id = :jockeyId and e.status <> 'SCRATCHED' and r.status <> 'CANCELLED' and m.meetingDate = :day")
    List<RaceEntry> findJockeyRides(@Param("jockeyId") Long jockeyId, @Param("day") LocalDate day);

    /** The horse's live runs on a race day (a horse runs at most once a day). */
    @Query("select e from RaceEntry e join fetch e.race r join fetch r.meeting m "
            + "where e.horse.id = :horseId and e.status <> 'SCRATCHED' and r.status <> 'CANCELLED' and m.meetingDate = :day")
    List<RaceEntry> findHorseRuns(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    @Query("select count(e) from RaceEntry e where e.status in ('ENTERED', 'DECLARED') and e.race.meeting.meetingDate >= :from")
    long countUpcoming(@Param("from") LocalDate from);
}
