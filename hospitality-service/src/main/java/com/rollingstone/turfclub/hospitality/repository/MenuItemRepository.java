package com.rollingstone.turfclub.hospitality.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.MenuItem;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    @Query("select i from MenuItem i where i.outlet.id = :outletId order by i.name")
    List<MenuItem> findByOutlet(@Param("outletId") Long outletId);

    @Query("select i from MenuItem i where i.outlet.id = :outletId and i.active = true order by i.name")
    List<MenuItem> findActiveByOutlet(@Param("outletId") Long outletId);

    @Query("select count(i) from MenuItem i where i.outlet.id = :outletId and i.sku = :sku")
    long countSku(@Param("outletId") Long outletId, @Param("sku") String sku);
}
