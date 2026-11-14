package com.rollingstone.turfclub.inventory.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.inventory.domain.StockLocation;

public interface StockLocationRepository extends JpaRepository<StockLocation, Long> {

    @Query("select l from StockLocation l join fetch l.venue order by l.venue.code, l.code")
    List<StockLocation> findAllWithVenue();

    @Query("select l from StockLocation l join fetch l.venue where l.id = :id")
    Optional<StockLocation> findWithVenue(@Param("id") Long id);

    @Query("select count(l) from StockLocation l where l.venue.id = :venueId and l.code = :code")
    long countCode(@Param("venueId") Long venueId, @Param("code") String code);
}
