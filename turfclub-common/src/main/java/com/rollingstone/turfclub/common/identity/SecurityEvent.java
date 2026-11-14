package com.rollingstone.turfclub.common.identity;

import java.time.LocalDateTime;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** audit_compliance.security_event - logins, failures, access denials. */
@Entity
@Table(name = "security_event", catalog = "audit_compliance")
public class SecurityEvent extends AuditableEntity {

    @Column(name = "event_time", insertable = false, updatable = false)
    private LocalDateTime eventTime;

    @Column(name = "actor", length = 128)
    private String actor;

    @Column(name = "event_type", nullable = false, length = 70)
    private String eventType;

    @Column(name = "resource", length = 200)
    private String resource;

    @Column(name = "outcome", nullable = false, length = 30)
    private String outcome;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "request_id", length = 128)
    private String requestId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details")
    private String details;

    public LocalDateTime getEventTime() {
        return eventTime;
    }

    public String getActor() {
        return actor;
    }

    public void setActor(String actor) {
        this.actor = actor;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getResource() {
        return resource;
    }

    public void setResource(String resource) {
        this.resource = resource;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }
}
