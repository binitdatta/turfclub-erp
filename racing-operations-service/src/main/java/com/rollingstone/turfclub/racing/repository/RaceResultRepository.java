package com.rollingstone.turfclub.racing.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.racing.domain.RaceResult;

public interface RaceResultRepository extends JpaRepository<RaceResult, Long>, JpaSpecificationExecutor<RaceResult> {

    @Query("select r from RaceResult r join fetch r.entry e join fetch e.horse left join fetch e.jockey left join fetch e.trainer "
            + "where e.race.id = :raceId order by case when r.finishPosition is null then 1 else 0 end, r.finishPosition, e.saddleclothNo")
    List<RaceResult> findByRace(@Param("raceId") Long raceId);

    @Query("select count(r) from RaceResult r where r.entry.race.meeting.meetingDate >= :from and r.officialAt is not null")
    long countOfficialSince(@Param("from") LocalDate from);

    @Override
    @EntityGraph(attributePaths = {"entry", "entry.race", "entry.race.meeting", "entry.horse", "entry.jockey", "entry.trainer"})
    Page<RaceResult> findAll(Specification<RaceResult> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"entry", "entry.race", "entry.race.meeting", "entry.horse", "entry.jockey", "entry.trainer"})
    List<RaceResult> findAll(Specification<RaceResult> spec, Sort sort);
}
