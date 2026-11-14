package com.rollingstone.turfclub.wagering.repository;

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

import com.rollingstone.turfclub.wagering.domain.PoolSettlement;

public interface PoolSettlementRepository extends JpaRepository<PoolSettlement, Long>, JpaSpecificationExecutor<PoolSettlement> {

    @Query("select s from PoolSettlement s where s.pool.id = :poolId")
    Optional<PoolSettlement> findByPool(@Param("poolId") Long poolId);

    @Query("select s from PoolSettlement s join fetch s.pool p where p.race.id = :raceId order by p.id")
    List<PoolSettlement> findByRace(@Param("raceId") Long raceId);

    @Override
    @EntityGraph(attributePaths = {"pool", "pool.race", "pool.race.meeting"})
    Page<PoolSettlement> findAll(Specification<PoolSettlement> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"pool", "pool.race", "pool.race.meeting"})
    List<PoolSettlement> findAll(Specification<PoolSettlement> spec, Sort sort);
}
