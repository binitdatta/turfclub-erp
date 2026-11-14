package com.rollingstone.turfclub.hospitality.repository;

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

import com.rollingstone.turfclub.hospitality.domain.ClubEvent;

import jakarta.persistence.LockModeType;

public interface ClubEventRepository extends JpaRepository<ClubEvent, Long>, JpaSpecificationExecutor<ClubEvent> {

    @Query("select e from ClubEvent e join fetch e.outlet o join fetch o.venue where e.id = :id")
    Optional<ClubEvent> findDetailed(@Param("id") Long id);

    /** SELECT ... FOR UPDATE - serialises bookings against the capacity. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ClubEvent e join fetch e.outlet o join fetch o.venue where e.id = :id")
    Optional<ClubEvent> lockById(@Param("id") Long id);

    @Query("select e from ClubEvent e join fetch e.outlet o join fetch o.venue where e.startAt >= :from and e.status in ('PUBLISHED', 'SOLD_OUT', 'DRAFT') "
            + "order by e.startAt")
    List<ClubEvent> findUpcoming(@Param("from") LocalDateTime from);

    @Query("select count(e) from ClubEvent e where e.eventCode = :code")
    long countCode(@Param("code") String code);

    @Override
    @EntityGraph(attributePaths = {"outlet"})
    Page<ClubEvent> findAll(Specification<ClubEvent> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"outlet"})
    List<ClubEvent> findAll(Specification<ClubEvent> spec, Sort sort);
}
