package com.rollingstone.turfclub.ap.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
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

import jakarta.persistence.LockModeType;

import com.rollingstone.turfclub.ap.domain.SupplierRef;

public interface SupplierRefRepository extends JpaRepository<SupplierRef, Long> {

    @Query("select s from ApSupplierRef s join fetch s.party where s.status = 'ACTIVE' order by s.supplierCode")
    List<SupplierRef> findActive();

    @Query("select s from ApSupplierRef s join fetch s.party order by s.supplierCode")
    List<SupplierRef> findAllWithParty();

    @Query("select s from ApSupplierRef s join fetch s.party where s.id = :id")
    Optional<SupplierRef> findWithParty(@Param("id") Long id);
}
