package com.rollingstone.turfclub.procurement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.procurement.domain.StockLocationRef;

public interface StockLocationRefRepository extends JpaRepository<StockLocationRef, Long> {

    @Query("select l from StockLocationRef l join fetch l.venue order by l.venue.code, l.code")
    List<StockLocationRef> findAllWithVenue();

    @Query("select l from StockLocationRef l join fetch l.venue where l.id = :id")
    Optional<StockLocationRef> findWithVenue(@Param("id") Long id);
}
