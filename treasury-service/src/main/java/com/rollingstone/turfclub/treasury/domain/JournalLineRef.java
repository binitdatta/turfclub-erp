package com.rollingstone.turfclub.treasury.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.hibernate.annotations.Immutable;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of financial_gl.journal_line - the book side of a bank reconciliation. */
@Entity(name = "TrJournalLineRef")
@Immutable
@Table(name = "journal_line", catalog = "financial_gl")
public class JournalLineRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journal_id")
    private JournalRef journal;

    @Column(name = "line_no")
    private Short lineNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id")
    private GlAccountRef account;

    @Column(name = "description")
    private String description;

    @Column(name = "debit")
    private BigDecimal debit;

    @Column(name = "credit")
    private BigDecimal credit;

    @Column(name = "party_id")
    private Long partyId;

    protected JournalLineRef() {
    }

    /** Bank view: a debit to the bank account is money in (positive). */
    public BigDecimal getAmount() {
        return debit.subtract(credit).setScale(2, RoundingMode.HALF_UP);
    }

    public Long getId() { return id; }
    public JournalRef getJournal() { return journal; }
    public Short getLineNo() { return lineNo; }
    public GlAccountRef getAccount() { return account; }
    public String getDescription() { return description; }
    public BigDecimal getDebit() { return debit; }
    public BigDecimal getCredit() { return credit; }
    public Long getPartyId() { return partyId; }
}
