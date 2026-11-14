package com.rollingstone.turfclub.core.domain;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * audit_compliance.business_exception - exceptions raised by any module (e.g. a failed GL posting,
 * a reconciliation break). Core shows them in one queue and lets an administrator resolve them.
 */
@Entity
@Table(name = "business_exception", catalog = "audit_compliance")
public class BusinessExceptionRecord extends AuditableEntity {

    @Column(name = "source_module", nullable = false, length = 50)
    private String sourceModule;

    @Column(name = "entity_ref", nullable = false, length = 120)
    private String entityRef;

    @Column(name = "exception_code", nullable = false, length = 80)
    private String exceptionCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "severity", nullable = false)
    private String severity;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details")
    private String details;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    public String getSourceModule() {
        return sourceModule;
    }

    public String getEntityRef() {
        return entityRef;
    }

    public String getExceptionCode() {
        return exceptionCode;
    }

    public String getSeverity() {
        return severity;
    }

    public String getDetails() {
        return details;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(LocalDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public boolean isResolved() {
        return resolvedAt != null;
    }
}
