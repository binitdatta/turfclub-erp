package com.rollingstone.turfclub.gl.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only monitor of integration.accounting_event_outbox (every module's events to the GL). */
@Entity
@Immutable
@Table(name = "accounting_event_outbox", catalog = "integration")
public class OutboxEventView {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "event_uuid")
    private String eventUuid;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "source_module")
    private String sourceModule;

    @Column(name = "event_code")
    private String eventCode;

    @Column(name = "source_reference")
    private String sourceReference;

    @Column(name = "event_date")
    private LocalDate eventDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency")
    private String currency;

    @Column(name = "amount")
    private BigDecimal amount;

    @Column(name = "party_id")
    private Long partyId;

    @Column(name = "description")
    private String description;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    /** INT UNSIGNED - MySQL reports it as INTEGER. */
    @Column(name = "attempts")
    private Integer attempts;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "journal_id")
    private Long journalId;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    protected OutboxEventView() {
    }

    public Long getId() { return id; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public String getEventUuid() { return eventUuid; }
    public Long getEntityId() { return entityId; }
    public String getSourceModule() { return sourceModule; }
    public String getEventCode() { return eventCode; }
    public String getSourceReference() { return sourceReference; }
    public LocalDate getEventDate() { return eventDate; }
    public String getCurrency() { return currency; }
    public BigDecimal getAmount() { return amount; }
    public Long getPartyId() { return partyId; }
    public String getDescription() { return description; }
    public String getStatus() { return status; }
    public Integer getAttempts() { return attempts; }
    public String getLastError() { return lastError; }
    public Long getJournalId() { return journalId; }
    public LocalDateTime getNextAttemptAt() { return nextAttemptAt; }
}
