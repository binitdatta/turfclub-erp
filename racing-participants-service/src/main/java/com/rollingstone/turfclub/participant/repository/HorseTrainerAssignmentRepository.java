package com.rollingstone.turfclub.participant.repository;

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
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.participant.domain.HorseTrainerAssignment;

public interface HorseTrainerAssignmentRepository extends JpaRepository<HorseTrainerAssignment, Long>, JpaSpecificationExecutor<HorseTrainerAssignment> {

    @Query("select a from HorseTrainerAssignment a join fetch a.horse join fetch a.trainer where a.id = :id")
    Optional<HorseTrainerAssignment> findWithRelations(@Param("id") Long id);

    @Query("select a from HorseTrainerAssignment a join fetch a.horse join fetch a.trainer where a.horse.id = :horseId "
            + "and a.startDate <= :day and (a.endDate is null or a.endDate >= :day)")
    List<HorseTrainerAssignment> findCurrent(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    @Query("select a from HorseTrainerAssignment a join fetch a.horse join fetch a.trainer where a.horse.id = :horseId "
            + "order by a.startDate desc")
    List<HorseTrainerAssignment> findHistory(@Param("horseId") Long horseId);

    @Query("select a from HorseTrainerAssignment a join fetch a.horse join fetch a.trainer where a.trainer.id = :trainerId "
            + "and a.startDate <= :day and (a.endDate is null or a.endDate >= :day) order by a.horse.registeredName")
    List<HorseTrainerAssignment> findCurrentByTrainer(@Param("trainerId") Long trainerId, @Param("day") LocalDate day);

    @Query("select count(a) from HorseTrainerAssignment a where a.horse.id = :horseId and a.startDate >= :day")
    long countStartingOnOrAfter(@Param("horseId") Long horseId, @Param("day") LocalDate day);

    @Query("select count(a) from HorseTrainerAssignment a where a.startDate <= :day and (a.endDate is null or a.endDate >= :day)")
    long countCurrent(@Param("day") LocalDate day);

    @Override
    @EntityGraph(attributePaths = {"horse", "trainer"})
    Page<HorseTrainerAssignment> findAll(Specification<HorseTrainerAssignment> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"horse", "trainer"})
    List<HorseTrainerAssignment> findAll(Specification<HorseTrainerAssignment> spec, Sort sort);
}
