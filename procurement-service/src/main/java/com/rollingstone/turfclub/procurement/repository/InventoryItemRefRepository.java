package com.rollingstone.turfclub.procurement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.InventoryItemRef;

public interface InventoryItemRefRepository extends JpaRepository<InventoryItemRef, Long> {

    @Query("select i from InventoryItemRef i join fetch i.category where i.active = true order by i.sku")
    List<InventoryItemRef> findActive();

    @Query("select i from InventoryItemRef i join fetch i.category where i.id = :id")
    Optional<InventoryItemRef> findWithCategory(@Param("id") Long id);
}
