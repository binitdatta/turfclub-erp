package com.rollingstone.turfclub.gl.domain;

/** financial_gl.gl_account.account_type. Debit-normal: ASSET, EXPENSE. Credit-normal: the rest. */
public enum AccountType {
    ASSET, LIABILITY, EQUITY, REVENUE, EXPENSE;

    public boolean isDebitNormal() {
        return this == ASSET || this == EXPENSE;
    }
}
