package com.rollingstone.turfclub.gl.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.gl.domain.JournalLine;
import com.rollingstone.turfclub.gl.repository.JournalLineRepository;
import com.rollingstone.turfclub.gl.repository.JournalRepository;

@Service
@Transactional(readOnly = true)
public class ReportService {

    /** Earliest date used for "since inception" balances. */
    public static final LocalDate INCEPTION = LocalDate.of(1900, 1, 1);

    public record TrialBalance(List<TrialBalanceRow> rows, BigDecimal totalDebit, BigDecimal totalCredit,
                               BigDecimal totalDebitBalance, BigDecimal totalCreditBalance) {
        public boolean balanced() {
            return totalDebit.compareTo(totalCredit) == 0;
        }
    }

    public record Ledger(BigDecimal opening, List<LedgerRow> rows, BigDecimal closing) {
    }

    private final JournalLineRepository lineRepository;
    private final JournalRepository journalRepository;

    public ReportService(JournalLineRepository lineRepository, JournalRepository journalRepository) {
        this.lineRepository = lineRepository;
        this.journalRepository = journalRepository;
    }

    public List<String> currencies(Long entityId) {
        return entityId == null ? List.of() : journalRepository.findCurrencies(entityId);
    }

    public TrialBalance trialBalance(Long entityId, String currency, LocalDate from, LocalDate to) {
        List<TrialBalanceRow> rows = lineRepository.trialBalance(entityId, currency,
                from == null ? INCEPTION : from, to == null ? LocalDate.now() : to);
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        BigDecimal debitBalance = BigDecimal.ZERO;
        BigDecimal creditBalance = BigDecimal.ZERO;
        for (TrialBalanceRow row : rows) {
            debit = debit.add(row.debit());
            credit = credit.add(row.credit());
            debitBalance = debitBalance.add(row.debitBalance());
            creditBalance = creditBalance.add(row.creditBalance());
        }
        return new TrialBalance(rows, debit, credit, debitBalance, creditBalance);
    }

    public Ledger ledger(Long accountId, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? INCEPTION : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        BigDecimal opening = lineRepository.balanceBefore(accountId, start);
        BigDecimal running = opening == null ? BigDecimal.ZERO : opening;
        BigDecimal openingValue = running;
        List<LedgerRow> rows = new ArrayList<>();
        for (JournalLine line : lineRepository.ledger(accountId, start, end)) {
            running = running.add(line.getDebit()).subtract(line.getCredit());
            rows.add(new LedgerRow(line.getJournal().getId(), line.getJournal().getJournalNo(),
                    line.getJournal().getJournalDate(), line.getJournal().getSourceModule(),
                    line.getJournal().getSourceReference(), line.getDescription(), line.getDebit(), line.getCredit(), running));
        }
        return new Ledger(openingValue, rows, running);
    }
}
