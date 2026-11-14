package com.rollingstone.turfclub.gl.service;

import java.math.BigDecimal;

/** One account line of the trial balance (constructed by JPQL "select new ..."). */
public record TrialBalanceRow(Long accountId, String accountCode, String accountName, String accountType,
                              BigDecimal debit, BigDecimal credit) {

    public TrialBalanceRow {
        debit = debit == null ? BigDecimal.ZERO : debit;
        credit = credit == null ? BigDecimal.ZERO : credit;
    }

    /** Debit minus credit. */
    public BigDecimal net() {
        return debit.subtract(credit);
    }

    public BigDecimal debitBalance() {
        return net().signum() > 0 ? net() : BigDecimal.ZERO;
    }

    public BigDecimal creditBalance() {
        return net().signum() < 0 ? net().negate() : BigDecimal.ZERO;
    }
}
