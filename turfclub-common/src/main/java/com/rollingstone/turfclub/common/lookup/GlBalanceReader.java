package com.rollingstone.turfclub.common.lookup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Read-only GL balances for the sub-ledger reconciliations (Stage 8): debit minus credit of all posted lines on an
 * account up to a date. A reversed journal and its reversal both count, so they cancel out.
 */
@Component
public class GlBalanceReader {

    /** One accounting event of a document, as the outbox sees it. */
    public record EventRow(String eventCode, String reference, BigDecimal amount, String debitAccount, String creditAccount,
                           String status, Long journalId, String lastError) {
    }

    private final JdbcTemplate jdbc;

    public GlBalanceReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Debit - credit (positive for a debit balance). */
    public BigDecimal balance(Long accountId, LocalDate asOf) {
        BigDecimal b = jdbc.queryForObject("SELECT COALESCE(SUM(l.debit - l.credit), 0) FROM financial_gl.journal_line l "
                + "JOIN financial_gl.journal j ON j.id = l.journal_id WHERE l.account_id = ? AND j.status IN ('POSTED', 'REVERSED') "
                + "AND j.journal_date <= ?", BigDecimal.class, accountId, asOf);
        return b == null ? BigDecimal.ZERO.setScale(2) : b.setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal balance(Long entityId, String accountCode, LocalDate asOf) {
        Long id = jdbc.queryForList("SELECT id FROM financial_gl.gl_account WHERE entity_id = ? AND account_code = ?", Long.class,
                entityId, accountCode).stream().findFirst().orElse(null);
        return id == null ? BigDecimal.ZERO.setScale(2) : balance(id, asOf);
    }

    /** Accounting events of this source reference prefix still waiting for the GL (PENDING / SENT / FAILED). */
    public long unpostedEvents(String sourceModule, String referencePrefix) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM integration.accounting_event_outbox WHERE source_module = ? "
                + "AND source_reference LIKE ? AND status <> 'POSTED'", Long.class, sourceModule, referencePrefix + "%");
        return n == null ? 0 : n;
    }

    /** The accounting events a document published (source reference = prefix or prefix-...). */
    public List<EventRow> events(String sourceModule, String reference) {
        return jdbc.query("SELECT event_code, source_reference, amount, debit_account_code, credit_account_code, status, journal_id, "
                + "last_error FROM integration.accounting_event_outbox WHERE source_module = ? "
                + "AND (source_reference = ? OR source_reference LIKE ?) ORDER BY id", (rs, n) -> new EventRow(rs.getString(1),
                rs.getString(2), rs.getBigDecimal(3).setScale(2, RoundingMode.HALF_UP), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getObject(7) == null ? null : rs.getLong(7), rs.getString(8)), sourceModule, reference, reference + "-%");
    }
}
