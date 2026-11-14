package com.rollingstone.turfclub.hospitality.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.hospitality.domain.Outlet;

import jakarta.persistence.LockModeType;

public interface OutletRepository extends JpaRepository<Outlet, Long> {

    @Query("select o from Outlet o join fetch o.venue order by o.venue.code, o.code")
    List<Outlet> findAllWithVenue();

    @Query("select o from Outlet o join fetch o.venue where o.id = :id")
    Optional<Outlet> findWithVenue(@Param("id") Long id);

    /** SELECT ... FOR UPDATE - serialises reservations of the outlet (table and capacity checks). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Outlet o join fetch o.venue where o.id = :id")
    Optional<Outlet> lockById(@Param("id") Long id);

    @Query("select count(o) from Outlet o where o.venue.id = :venueId and o.code = :code")
    long countCode(@Param("venueId") Long venueId, @Param("code") String code);
}
