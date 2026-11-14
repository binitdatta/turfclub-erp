package com.rollingstone.turfclub.prizes.repository;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.prizes.domain.PrizeSchedule;

public interface PrizeScheduleRepository extends JpaRepository<PrizeSchedule, Long> {

    @Query("select s from PrizeSchedule s where s.race.id = :raceId order by s.finishPosition")
    List<PrizeSchedule> findByRace(@Param("raceId") Long raceId);

    /** [raceId, lines, total] for a set of races. */
    @Query("select s.race.id, count(s), coalesce(sum(s.prizeAmount), 0) from PrizeSchedule s where s.race.id in :raceIds group by s.race.id")
    List<Object[]> totalsByRace(@Param("raceIds") List<Long> raceIds);

    @Query("select coalesce(sum(s.prizeAmount), 0) from PrizeSchedule s where s.race.id = :raceId")
    BigDecimal totalOfRace(@Param("raceId") Long raceId);
}
