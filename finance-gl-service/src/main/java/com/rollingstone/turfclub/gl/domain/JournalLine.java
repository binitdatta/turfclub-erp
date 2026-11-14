package com.rollingstone.turfclub.gl.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** financial_gl.journal_line - exactly one of debit / credit is positive (CHECK constraint). */
@Entity
@Table(name = "journal_line", catalog = "financial_gl")
public class JournalLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journal_id", nullable = false)
    private Journal journal;

    /** SMALLINT UNSIGNED - MySQL reports it as SMALLINT, so the field is a Short (validated by Hibernate). */
    @Column(name = "line_no", nullable = false)
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private GlAccount account;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "debit", nullable = false, precision = 19, scale = 4)
    private BigDecimal debit = BigDecimal.ZERO;

    @Column(name = "credit", nullable = false, precision = 19, scale = 4)
    private BigDecimal credit = BigDecimal.ZERO;

    @Column(name = "party_id")
    private Long partyId;

    public Journal getJournal() { return journal; }
    public void setJournal(Journal journal) { this.journal = journal; }
    public Integer getLineNo() { return lineNo == null ? null : lineNo.intValue(); }
    public void setLineNo(Integer lineNo) { this.lineNo = lineNo == null ? null : lineNo.shortValue(); }
    public GlAccount getAccount() { return account; }
    public void setAccount(GlAccount account) { this.account = account; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getDebit() { return debit; }
    public void setDebit(BigDecimal debit) { this.debit = debit; }
    public BigDecimal getCredit() { return credit; }
    public void setCredit(BigDecimal credit) { this.credit = credit; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
}
