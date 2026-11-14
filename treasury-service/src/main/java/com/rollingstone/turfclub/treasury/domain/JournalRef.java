package com.rollingstone.turfclub.treasury.domain;

import java.time.LocalDate;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Read-only view of financial_gl.journal (owned by finance-gl-service). */
@Entity(name = "TrJournalRef")
@Immutable
@Table(name = "journal", catalog = "financial_gl")
public class JournalRef {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "entity_id")
    private Long entityId;

    @Column(name = "journal_no")
    private String journalNo;

    @Column(name = "journal_date")
    private LocalDate journalDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    @Column(name = "source_module")
    private String sourceModule;

    @Column(name = "source_reference")
    private String sourceReference;

    protected JournalRef() {
    }

    public Long getId() { return id; }
    public Long getEntityId() { return entityId; }
    public String getJournalNo() { return journalNo; }
    public LocalDate getJournalDate() { return journalDate; }
    public String getStatus() { return status; }
    public String getSourceModule() { return sourceModule; }
    public String getSourceReference() { return sourceReference; }
}
