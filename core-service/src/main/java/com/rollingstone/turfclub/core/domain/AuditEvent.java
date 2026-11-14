package com.rollingstone.turfclub.core.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** audit_compliance.audit_event - written only by the database triggers; read-only here. */
@Entity
@Immutable
@Table(name = "audit_event", catalog = "audit_compliance")
public class AuditEvent {

    @Id
    @Column(name = "id")
    private Long id;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "event_uuid")
    private String eventUuid;

    @Column(name = "event_time")
    private LocalDateTime eventTime;

    @Column(name = "schema_name")
    private String schemaName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "record_id")
    private Long recordId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "action")
    private String action;

    @Column(name = "actor")
    private String actor;

    @Column(name = "request_id")
    private String requestId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_json")
    private String beforeJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_json")
    private String afterJson;

    protected AuditEvent() {
    }

    public Long getId() {
        return id;
    }

    public String getEventUuid() {
        return eventUuid;
    }

    public LocalDateTime getEventTime() {
        return eventTime;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public String getTableName() {
        return tableName;
    }

    public Long getRecordId() {
        return recordId;
    }

    public String getAction() {
        return action;
    }

    public String getActor() {
        return actor;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getBeforeJson() {
        return beforeJson;
    }

    public String getAfterJson() {
        return afterJson;
    }
}
