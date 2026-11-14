package com.rollingstone.turfclub.inventory.repository;

import java.time.LocalDateTime;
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

import com.rollingstone.turfclub.inventory.domain.StockMovement;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long>, JpaSpecificationExecutor<StockMovement> {

    @Query("select m from StockMovement m join fetch m.item i join fetch i.category left join fetch m.lot "
            + "left join fetch m.fromLocation left join fetch m.toLocation where m.id = :id")
    Optional<StockMovement> findDetailed(@Param("id") Long id);

    /** Idempotency of API receipts / returns: one movement per type and source reference. */
    @Query("select m from StockMovement m join fetch m.item left join fetch m.fromLocation left join fetch m.toLocation where m.movementType = :type and m.referenceType = :refType and m.referenceId = :refId")
    Optional<StockMovement> findByReference(@Param("type") String type, @Param("refType") String refType, @Param("refId") Long refId);

    @Query("select m from StockMovement m join fetch m.item left join fetch m.lot left join fetch m.fromLocation "
            + "left join fetch m.toLocation where m.item.id = :itemId order by m.movedAt desc, m.id desc")
    List<StockMovement> findRecentOfItem(@Param("itemId") Long itemId, Pageable pageable);

    @Query("select m from StockMovement m join fetch m.item left join fetch m.fromLocation left join fetch m.toLocation "
            + "order by m.id desc")
    List<StockMovement> findRecent(Pageable pageable);

    @Query("select count(m) from StockMovement m where m.movedAt >= :since")
    long countSince(@Param("since") LocalDateTime since);

    @Override
    @EntityGraph(attributePaths = {"item", "lot", "fromLocation", "toLocation"})
    Page<StockMovement> findAll(Specification<StockMovement> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"item", "lot", "fromLocation", "toLocation"})
    List<StockMovement> findAll(Specification<StockMovement> spec, Sort sort);
}
