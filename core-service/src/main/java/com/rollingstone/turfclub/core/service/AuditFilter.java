package com.rollingstone.turfclub.core.service;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

/** Query-string filter of the audit trail grid (bound with @ModelAttribute). */
public class AuditFilter {

    private String schema;
    private String table;
    private String action;
    private Long recordId;
    private String actor;
    private String requestId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate to;

    public String getSchema() { return schema; }
    public void setSchema(String schema) { this.schema = schema; }
    public String getTable() { return table; }
    public void setTable(String table) { this.table = table; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Long getRecordId() { return recordId; }
    public void setRecordId(Long recordId) { this.recordId = recordId; }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public LocalDate getFrom() { return from; }
    public void setFrom(LocalDate from) { this.from = from; }
    public LocalDate getTo() { return to; }
    public void setTo(LocalDate to) { this.to = to; }
}
