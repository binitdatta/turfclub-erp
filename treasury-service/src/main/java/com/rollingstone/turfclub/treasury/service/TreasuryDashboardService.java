package com.rollingstone.turfclub.treasury.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.treasury.domain.BankAccount;

/** Cash position: per bank account its GL (book) balance, last reconciled statement and unmatched lines. */
@Service
@Transactional(readOnly = true)
public class TreasuryDashboardService {

    public record Position(BankAccount account, BigDecimal bookBalance, LocalDate lastStatement, BigDecimal lastClosing, long unmatched) {
    }

    private final BankAccountService accounts;
    private final StatementService statements;
    private final ReconciliationService reconciliations;

    public TreasuryDashboardService(BankAccountService accounts, StatementService statements, ReconciliationService reconciliations) {
        this.accounts = accounts;
        this.statements = statements;
        this.reconciliations = reconciliations;
    }

    public List<Position> positions() {
        List<Position> out = new ArrayList<>();
        for (BankAccount b : accounts.all()) {
            out.add(new Position(b, accounts.bookBalance(b), reconciliations.lastStatementDate(b.getId()),
                    reconciliations.lastClosing(b.getId()), statements.countUnmatched(b.getId())));
        }
        return out;
    }

    public BigDecimal totalBook(List<Position> positions) {
        return positions.stream().filter(p -> p.account().isActive()).map(Position::bookBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
