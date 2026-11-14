package com.rollingstone.turfclub.hospitality.repository;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.PosOrderLine;

public interface PosOrderLineRepository extends JpaRepository<PosOrderLine, Long> {

    @Query("select l from PosOrderLine l join fetch l.menuItem where l.order.id = :orderId order by l.id")
    List<PosOrderLine> findByOrder(@Param("orderId") Long orderId);

    /** [orderId, total] for a set of orders (grids). */
    @Query("select l.order.id, coalesce(sum(l.lineTotal), 0) from PosOrderLine l where l.order.id in :orderIds group by l.order.id")
    List<Object[]> totals(@Param("orderIds") List<Long> orderIds);

    @Query("select coalesce(sum(l.lineTotal), 0) from PosOrderLine l where l.order.id = :orderId")
    BigDecimal totalOf(@Param("orderId") Long orderId);
}
