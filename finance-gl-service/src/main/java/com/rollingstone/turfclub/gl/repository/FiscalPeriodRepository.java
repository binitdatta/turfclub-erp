package com.rollingstone.turfclub.gl.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.gl.domain.FiscalPeriod;

public interface FiscalPeriodRepository extends JpaRepository<FiscalPeriod, Long> {

    @Query("select p from FiscalPeriod p join fetch p.entity where p.entity.id = :entityId order by p.startDate desc")
    List<FiscalPeriod> findByEntity(@Param("entityId") Long entityId);

    @Query("select p from FiscalPeriod p join fetch p.entity where p.entity.id = :entityId "
            + "and :date between p.startDate and p.endDate")
    Optional<FiscalPeriod> findCovering(@Param("entityId") Long entityId, @Param("date") LocalDate date);

    @Query("select p from FiscalPeriod p join fetch p.entity where p.id = :id")
    Optional<FiscalPeriod> findWithEntity(@Param("id") Long id);

    @Query("select count(p) from FiscalPeriod p where p.status = 'OPEN'")
    long countOpen();
}
