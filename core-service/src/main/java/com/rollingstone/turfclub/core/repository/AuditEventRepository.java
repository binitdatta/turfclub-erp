package com.rollingstone.turfclub.core.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.rollingstone.turfclub.core.domain.AuditEvent;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long>, JpaSpecificationExecutor<AuditEvent> {

    long countByEventTimeAfter(LocalDateTime after);

    @Query("select a from AuditEvent a where a.schemaName = :schema and a.tableName = :table and a.recordId = :recordId "
            + "order by a.eventTime desc, a.id desc")
    List<AuditEvent> findHistory(@Param("schema") String schema, @Param("table") String table, @Param("recordId") Long recordId);

    @Query("select distinct a.schemaName from AuditEvent a order by a.schemaName")
    List<String> findSchemas();

    @Query("select distinct a.tableName from AuditEvent a order by a.tableName")
    List<String> findTables();
}
