package com.rollingstone.turfclub.hospitality.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.DiningTable;

public interface DiningTableRepository extends JpaRepository<DiningTable, Long> {

    @Query("select t from DiningTable t where t.outlet.id = :outletId order by t.tableCode")
    List<DiningTable> findByOutlet(@Param("outletId") Long outletId);

    @Query("select t from DiningTable t where t.outlet.id = :outletId and t.active = true and t.seatCount >= :size "
            + "order by t.seatCount, t.tableCode")
    List<DiningTable> findFitting(@Param("outletId") Long outletId, @Param("size") Short size);

    @Query("select count(t) from DiningTable t where t.outlet.id = :outletId and t.tableCode = :code and (:excludeId is null or t.id <> :excludeId)")
    long countCode(@Param("outletId") Long outletId, @Param("code") String code, @Param("excludeId") Long excludeId);
}
