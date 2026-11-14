package com.rollingstone.turfclub.hospitality.repository;

import java.math.BigDecimal;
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

import com.rollingstone.turfclub.hospitality.domain.PosOrder;

import jakarta.persistence.LockModeType;

public interface PosOrderRepository extends JpaRepository<PosOrder, Long>, JpaSpecificationExecutor<PosOrder> {

    @Query("select o from PosOrder o join fetch o.outlet ou join fetch ou.venue left join fetch o.reservation "
            + "left join fetch o.member m left join fetch m.party where o.id = :id")
    Optional<PosOrder> findDetailed(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PosOrder o join fetch o.outlet ou join fetch ou.venue left join fetch o.reservation "
            + "left join fetch o.member m left join fetch m.party where o.id = :id")
    Optional<PosOrder> lockById(@Param("id") Long id);

    @Query("select o from PosOrder o join fetch o.outlet where o.reservation.id = :reservationId order by o.id")
    List<PosOrder> findByReservation(@Param("reservationId") Long reservationId);

    @Query("select o from PosOrder o join fetch o.outlet where o.member.id = :memberId order by o.orderedAt desc")
    List<PosOrder> findByMember(@Param("memberId") Long memberId);

    @Query("select count(o) from PosOrder o where o.status = :status")
    long countByStatus(@Param("status") String status);

    @Query("select coalesce(sum(l.lineTotal), 0) from PosOrderLine l where l.order.status = 'PAID' and l.order.orderedAt >= :since")
    BigDecimal paidSince(@Param("since") LocalDateTime since);

    @Override
    @EntityGraph(attributePaths = {"outlet", "member", "member.party", "reservation"})
    Page<PosOrder> findAll(Specification<PosOrder> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"outlet", "member", "member.party", "reservation"})
    List<PosOrder> findAll(Specification<PosOrder> spec, Sort sort);
}
