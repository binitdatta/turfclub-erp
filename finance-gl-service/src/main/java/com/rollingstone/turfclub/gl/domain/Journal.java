package com.rollingstone.turfclub.gl.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

/**
 * financial_gl.journal. Java only ever creates and edits DRAFT journals; status and posted_at are
 * changed exclusively by the post_journal / reverse_journal procedures, so they are not updatable here
 * and @DynamicUpdate keeps Hibernate from rewriting columns it did not change.
 */
@Entity
@DynamicUpdate
@Table(name = "journal", catalog = "financial_gl")
public class Journal extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entity_id", nullable = false)
    private LegalEntityRef entity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "period_id", nullable = false)
    private FiscalPeriod period;

    @Column(name = "journal_no", nullable = false, length = 70)
    private String journalNo;

    @Column(name = "journal_date", nullable = false)
    private LocalDate journalDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "source_module", nullable = false, length = 50)
    private String sourceModule;

    @Column(name = "source_reference", nullable = false, length = 100)
    private String sourceReference;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status", nullable = false, updatable = false)
    private String status = JournalStatus.DRAFT.name();

    @Column(name = "posted_at", insertable = false, updatable = false)
    private LocalDateTime postedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_id", insertable = false, updatable = false)
    private Journal reversalOf;

    @OneToMany(mappedBy = "journal", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    private List<JournalLine> lines = new ArrayList<>();

    public boolean isDraft() {
        return JournalStatus.DRAFT.name().equals(status);
    }

    public boolean isPosted() {
        return JournalStatus.POSTED.name().equals(status);
    }

    public BigDecimal getTotalDebit() {
        return lines.stream().map(JournalLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalCredit() {
        return lines.stream().map(JournalLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void addLine(JournalLine line) {
        line.setJournal(this);
        lines.add(line);
    }

    public LegalEntityRef getEntity() { return entity; }
    public void setEntity(LegalEntityRef entity) { this.entity = entity; }
    public FiscalPeriod getPeriod() { return period; }
    public void setPeriod(FiscalPeriod period) { this.period = period; }
    public String getJournalNo() { return journalNo; }
    public void setJournalNo(String journalNo) { this.journalNo = journalNo; }
    public LocalDate getJournalDate() { return journalDate; }
    public void setJournalDate(LocalDate journalDate) { this.journalDate = journalDate; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getSourceModule() { return sourceModule; }
    public void setSourceModule(String sourceModule) { this.sourceModule = sourceModule; }
    public String getSourceReference() { return sourceReference; }
    public void setSourceReference(String sourceReference) { this.sourceReference = sourceReference; }
    public String getStatus() { return status; }
    public LocalDateTime getPostedAt() { return postedAt; }
    public Journal getReversalOf() { return reversalOf; }
    public List<JournalLine> getLines() { return lines; }
}
