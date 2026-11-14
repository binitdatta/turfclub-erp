package com.rollingstone.turfclub.core.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.rollingstone.turfclub.core.domain.LegalEntity;

public interface LegalEntityRepository extends JpaRepository<LegalEntity, Long>, JpaSpecificationExecutor<LegalEntity> {

    Optional<LegalEntity> findByCode(String code);

    List<LegalEntity> findAllByOrderByCode();

    long countByActiveTrue();
}
