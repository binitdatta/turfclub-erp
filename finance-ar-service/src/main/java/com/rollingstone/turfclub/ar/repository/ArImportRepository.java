package com.rollingstone.turfclub.ar.repository;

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

import com.rollingstone.turfclub.ar.domain.ArImport;

public interface ArImportRepository extends JpaRepository<ArImport, Long>, JpaSpecificationExecutor<ArImport> {

    @Query("select count(a) from ArImport a where a.result = :result")
    long countResult(@Param("result") String result);

    @Query("select count(a) from ArImport a where a.outboxEventId = :id")
    long countEvent(@Param("id") Long outboxEventId);

    @Override
    @EntityGraph(attributePaths = {"invoice"})
    Page<ArImport> findAll(Specification<ArImport> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"invoice"})
    List<ArImport> findAll(Specification<ArImport> spec, Sort sort);
}
