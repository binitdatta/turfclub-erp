package com.rollingstone.turfclub.gl.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import com.rollingstone.turfclub.gl.domain.OutboxEventView;

public interface OutboxEventViewRepository extends JpaRepository<OutboxEventView, Long>, JpaSpecificationExecutor<OutboxEventView> {

    @Query("select count(o) from OutboxEventView o where o.status = 'FAILED'")
    long countFailed();

    @Query("select count(o) from OutboxEventView o where o.status in ('PENDING','SENT')")
    long countPending();
}
