package com.rollingstone.turfclub.racing.repository;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

import com.rollingstone.turfclub.racing.domain.RaceCardRow;

/** Read-only access to v_race_card. */
public interface RaceCardRowRepository extends Repository<RaceCardRow, Long>, JpaSpecificationExecutor<RaceCardRow> {

    @Override
    Page<RaceCardRow> findAll(Specification<RaceCardRow> spec, Pageable pageable);

    @Override
    List<RaceCardRow> findAll(Specification<RaceCardRow> spec, Sort sort);
}
