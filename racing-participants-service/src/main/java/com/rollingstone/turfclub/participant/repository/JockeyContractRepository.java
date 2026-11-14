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

import com.rollingstone.turfclub.participant.domain.JockeyContract;

public interface JockeyContractRepository extends JpaRepository<JockeyContract, Long>, JpaSpecificationExecutor<JockeyContract> {

    @Query("select c from JockeyContract c join fetch c.jockey join fetch c.entity where c.id = :id")
    Optional<JockeyContract> findWithRelations(@Param("id") Long id);

    @Query("select c from JockeyContract c join fetch c.jockey join fetch c.entity where c.jockey.id = :jockeyId "
            + "order by c.startDate desc")
    List<JockeyContract> findByJockey(@Param("jockeyId") Long jockeyId);

    @Query("select count(c) from JockeyContract c where c.jockey.id = :jockeyId and c.entity.id = :entityId "
            + "and c.startDate <= :to and (c.endDate is null or c.endDate >= :from) and (:excludeId is null or c.id <> :excludeId)")
    long countOverlapping(@Param("jockeyId") Long jockeyId, @Param("entityId") Long entityId, @Param("from") LocalDate from,
                          @Param("to") LocalDate to, @Param("excludeId") Long excludeId);

    @Query("select count(c) from JockeyContract c where c.startDate <= :day and (c.endDate is null or c.endDate >= :day)")
    long countCurrent(@Param("day") LocalDate day);

    @Override
    @EntityGraph(attributePaths = {"jockey", "entity"})
    Page<JockeyContract> findAll(Specification<JockeyContract> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"jockey", "entity"})
    List<JockeyContract> findAll(Specification<JockeyContract> spec, Sort sort);
}
