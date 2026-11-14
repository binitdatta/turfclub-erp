package com.rollingstone.turfclub.inventory.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.inventory.domain.InventoryItem;

import jakarta.persistence.LockModeType;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long>, JpaSpecificationExecutor<InventoryItem> {

    @Query("select i from InventoryItem i join fetch i.category where i.id = :id")
    Optional<InventoryItem> findWithCategory(@Param("id") Long id);

    /** SELECT ... FOR UPDATE on the item - serialises movements of the item (no-negative-stock check). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InventoryItem i where i.id = :id")
    Optional<InventoryItem> lockById(@Param("id") Long id);

    @Query("select i from InventoryItem i join fetch i.category where i.active = true order by i.sku")
    List<InventoryItem> findActive();

    @Query("select count(i) from InventoryItem i where i.sku = :sku")
    long countSku(@Param("sku") String sku);

    @Query("select count(i) from InventoryItem i where i.active = true")
    long countActive();

    @Override
    @EntityGraph(attributePaths = {"category"})
    Page<InventoryItem> findAll(Specification<InventoryItem> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category"})
    List<InventoryItem> findAll(Specification<InventoryItem> spec, Sort sort);
}
