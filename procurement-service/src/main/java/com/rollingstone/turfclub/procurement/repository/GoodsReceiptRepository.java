package com.rollingstone.turfclub.procurement.repository;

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
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.GoodsReceipt;

import jakarta.persistence.LockModeType;

public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, Long>, JpaSpecificationExecutor<GoodsReceipt> {

    @Query("select g from GoodsReceipt g join fetch g.purchaseOrder o join fetch o.supplier s join fetch s.party "
            + "join fetch g.receivedBy where g.id = :id")
    Optional<GoodsReceipt> findDetailed(@Param("id") Long id);

    /** Locks only the receipt row (no joins: FOR UPDATE would also lock the joined party rows). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GoodsReceipt g where g.id = :id")
    Optional<GoodsReceipt> lockById(@Param("id") Long id);

    @Query("select g from GoodsReceipt g join fetch g.receivedBy where g.purchaseOrder.id = :id order by g.id")
    List<GoodsReceipt> findByOrder(@Param("id") Long poId);

    @Query("select count(g) from GoodsReceipt g where g.status = 'DRAFT' and g.purchaseOrder.id = :id")
    long countDrafts(@Param("id") Long poId);

    @Query("select count(g) from GoodsReceipt g where g.status = 'POSTED' and g.receivedAt >= :since")
    long countPostedSince(@Param("since") LocalDateTime since);

    @Query("select g from GoodsReceipt g join fetch g.purchaseOrder o join fetch o.supplier s join fetch s.party "
            + "order by g.id desc")
    List<GoodsReceipt> findRecent(Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"purchaseOrder", "purchaseOrder.supplier", "purchaseOrder.supplier.party", "receivedBy"})
    Page<GoodsReceipt> findAll(Specification<GoodsReceipt> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"purchaseOrder", "purchaseOrder.supplier", "purchaseOrder.supplier.party", "receivedBy"})
    List<GoodsReceipt> findAll(Specification<GoodsReceipt> spec, Sort sort);
}
