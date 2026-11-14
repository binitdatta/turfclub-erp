package com.rollingstone.turfclub.wagering.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.wagering.domain.WinningDividend;

public interface WinningDividendRepository extends JpaRepository<WinningDividend, Long> {

    @Query("select d from WinningDividend d where d.settlement.id = :settlementId order by d.id")
    List<WinningDividend> findBySettlement(@Param("settlementId") Long settlementId);

    @Query("select d from WinningDividend d join fetch d.settlement s join fetch s.pool p where p.race.id = :raceId order by p.id, d.id")
    List<WinningDividend> findByRace(@Param("raceId") Long raceId);
}
