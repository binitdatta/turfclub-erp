package com.rollingstone.turfclub.gl.service;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One line of the account ledger with its running balance (debit minus credit). */
public record LedgerRow(Long journalId, String journalNo, LocalDate journalDate, String sourceModule,
                        String sourceReference, String description, BigDecimal debit, BigDecimal credit,
                        BigDecimal runningBalance) {
}
