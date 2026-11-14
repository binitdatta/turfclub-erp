package com.rollingstone.turfclub.inventory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.inventory.domain.ItemCategory;

public interface ItemCategoryRepository extends JpaRepository<ItemCategory, Long> {

    @Query("select c from ItemCategory c order by c.code")
    List<ItemCategory> findAllOrdered();

    @Query("select count(c) from ItemCategory c where c.code = :code")
    long countCode(@Param("code") String code);
}
