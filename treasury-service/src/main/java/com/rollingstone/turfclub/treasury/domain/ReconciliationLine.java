package com.rollingstone.turfclub.treasury.domain;

import java.math.BigDecimal;

import com.rollingstone.turfclub.common.persistence.AuditableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** treasury.bank_reconciliation_line - a statement line matched to the GL line on the bank's account. */
@Entity
@Table(name = "bank_reconciliation_line", catalog = "treasury")
public class ReconciliationLine extends AuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reconciliation_id", nullable = false, updatable = false)
    private BankReconciliation reconciliation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bank_transaction_id", nullable = false, updatable = false)
    private BankTransaction transaction;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journal_line_id", updatable = false)
    private JournalLineRef journalLine;

    @Column(name = "matched_amount", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal matchedAmount;

    public BankReconciliation getReconciliation() { return reconciliation; }
    public void setReconciliation(BankReconciliation reconciliation) { this.reconciliation = reconciliation; }
    public BankTransaction getTransaction() { return transaction; }
    public void setTransaction(BankTransaction transaction) { this.transaction = transaction; }
    public JournalLineRef getJournalLine() { return journalLine; }
    public void setJournalLine(JournalLineRef journalLine) { this.journalLine = journalLine; }
    public BigDecimal getMatchedAmount() { return matchedAmount; }
    public void setMatchedAmount(BigDecimal matchedAmount) { this.matchedAmount = matchedAmount; }
}
