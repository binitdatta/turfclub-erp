package com.rollingstone.turfclub.horse.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.horse.domain.HorseDocument;

public interface HorseDocumentRepository extends JpaRepository<HorseDocument, Long>, JpaSpecificationExecutor<HorseDocument> {

    List<HorseDocument> findByHorseIdOrderByDocumentTypeAscIdDesc(Long horseId);

    @Query("select count(d) from HorseDocument d where d.expiresOn is not null and d.expiresOn >= :today and d.expiresOn <= :until")
    long countExpiringBetween(@Param("today") LocalDate today, @Param("until") LocalDate until);

    @Query("select count(d) from HorseDocument d where d.expiresOn is not null and d.expiresOn < :today")
    long countExpired(@Param("today") LocalDate today);

    long countByVerifiedAtIsNull();

    @Override
    @EntityGraph(attributePaths = {"horse"})
    Page<HorseDocument> findAll(Specification<HorseDocument> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"horse"})
    List<HorseDocument> findAll(Specification<HorseDocument> spec, Sort sort);
}
