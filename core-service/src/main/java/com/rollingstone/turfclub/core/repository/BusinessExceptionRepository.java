package com.rollingstone.turfclub.core.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.rollingstone.turfclub.core.domain.BusinessExceptionRecord;

public interface BusinessExceptionRepository extends JpaRepository<BusinessExceptionRecord, Long>,
        JpaSpecificationExecutor<BusinessExceptionRecord> {

    long countByResolvedAtIsNull();
}
