package com.rollingstone.turfclub.ar.domain;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** financial_ar.ar_import (Stage 8) - one row per outbox event AR took over; unique on the event, so imports never repeat. */
@Entity
@Table(name = "ar_import", catalog = "financial_ar")
public class ArImport extends AuditableEntity {

    @Column(name = "outbox_event_id", nullable = false, updatable = false)
    private Long outboxEventId;

    @Column(name = "source_module", nullable = false, updatable = false, length = 50)
    private String sourceModule;

    @Column(name = "event_code", nullable = false, updatable = false, length = 80)
    private String eventCode;

    @Column(name = "source_reference", nullable = false, updatable = false, length = 100)
    private String sourceReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_id")
    private ArInvoice invoice;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "result", nullable = false)
    private String result;

    @Column(name = "message", length = 500)
    private String message;

    public Long getOutboxEventId() { return outboxEventId; }
    public void setOutboxEventId(Long outboxEventId) { this.outboxEventId = outboxEventId; }
    public String getSourceModule() { return sourceModule; }
    public void setSourceModule(String sourceModule) { this.sourceModule = sourceModule; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }
    public String getSourceReference() { return sourceReference; }
    public void setSourceReference(String sourceReference) { this.sourceReference = sourceReference; }
    public ArInvoice getInvoice() { return invoice; }
    public void setInvoice(ArInvoice invoice) { this.invoice = invoice; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
}
