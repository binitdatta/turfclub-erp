package com.rollingstone.turfclub.core.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.Venue;

public interface VenueRepository extends JpaRepository<Venue, Long>, JpaSpecificationExecutor<Venue> {

    @Query("select v from Venue v join fetch v.entity where v.id = :id")
    Optional<Venue> findWithEntity(@Param("id") Long id);

    @Query("select v from Venue v join fetch v.entity order by v.code")
    List<Venue> findAllWithEntity();

    /** Used by the paged grid: the entity is fetched in the same query. */
    @Override
    @EntityGraph(attributePaths = "entity")
    org.springframework.data.domain.Page<Venue> findAll(org.springframework.data.jpa.domain.Specification<Venue> spec,
                                                         org.springframework.data.domain.Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "entity")
    List<Venue> findAll(org.springframework.data.jpa.domain.Specification<Venue> spec,
                        org.springframework.data.domain.Sort sort);
}
