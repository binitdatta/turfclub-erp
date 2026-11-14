package com.rollingstone.turfclub.gl.form;

import java.math.BigDecimal;

import com.rollingstone.turfclub.gl.domain.JournalLine;

/** One editable row of the journal entry grid. Blank rows are ignored on save. */
public class JournalLineForm {

    private Long accountId;
    private String description;
    private BigDecimal debit;
    private BigDecimal credit;
    private Long partyId;

    public static JournalLineForm from(JournalLine l) {
        JournalLineForm f = new JournalLineForm();
        f.accountId = l.getAccount().getId();
        f.description = l.getDescription();
        f.debit = l.getDebit() == null || l.getDebit().signum() == 0 ? null : l.getDebit();
        f.credit = l.getCredit() == null || l.getCredit().signum() == 0 ? null : l.getCredit();
        f.partyId = l.getPartyId();
        return f;
    }

    public boolean isBlank() {
        return accountId == null && isZero(debit) && isZero(credit) && (description == null || description.isBlank());
    }

    public BigDecimal debitOrZero() {
        return debit == null ? BigDecimal.ZERO : debit;
    }

    public BigDecimal creditOrZero() {
        return credit == null ? BigDecimal.ZERO : credit;
    }

    private static boolean isZero(BigDecimal value) {
        return value == null || value.signum() == 0;
    }

    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getDebit() { return debit; }
    public void setDebit(BigDecimal debit) { this.debit = debit; }
    public BigDecimal getCredit() { return credit; }
    public void setCredit(BigDecimal credit) { this.credit = credit; }
    public Long getPartyId() { return partyId; }
    public void setPartyId(Long partyId) { this.partyId = partyId; }
}
