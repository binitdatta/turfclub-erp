package com.rollingstone.turfclub.inventory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.inventory.domain.StockLot;

public interface StockLotRepository extends JpaRepository<StockLot, Long> {

    @Query("select l from StockLot l where l.item.id = :itemId order by l.expiresOn, l.lotNumber")
    List<StockLot> findByItem(@Param("itemId") Long itemId);

    @Query("select count(l) from StockLot l where l.item.id = :itemId and l.lotNumber = :lotNumber")
    long countNumber(@Param("itemId") Long itemId, @Param("lotNumber") String lotNumber);
}
