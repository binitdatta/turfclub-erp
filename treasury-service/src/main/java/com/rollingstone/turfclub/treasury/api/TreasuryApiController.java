package com.rollingstone.turfclub.treasury.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.service.StatementService;
import com.rollingstone.turfclub.treasury.service.StatementService.TransactionFilter;
import com.rollingstone.turfclub.treasury.service.TreasuryDashboardService;
import com.rollingstone.turfclub.treasury.service.TreasuryDashboardService.Position;

/**
 * Treasury REST API (bearer tokens; GET needs SVC_READ or TREASURY_VIEW).
 * <ul>
 *   <li>GET /api/v1/cash-position - every bank account with its book (GL) balance and last reconciled statement</li>
 *   <li>GET /api/v1/bank-accounts/{id}/transactions?status= - the latest 200 statement lines</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class TreasuryApiController {

    public record PositionDto(Long id, String bank, String accountMask, String currency, String glAccount, String status,
                              BigDecimal bookBalance, LocalDate lastStatement, BigDecimal lastClosing, long unmatchedLines) {
        static PositionDto of(Position p) {
            return new PositionDto(p.account().getId(), p.account().getBankName(), p.account().getAccountMask(), p.account().getCurrency(),
                    p.account().getGlAccount().getAccountCode(), p.account().getStatus(), p.bookBalance(), p.lastStatement(), p.lastClosing(),
                    p.unmatched());
        }
    }

    public record CashPositionDto(BigDecimal totalBook, List<PositionDto> accounts) {
    }

    public record TransactionDto(Long id, LocalDate valueDate, String reference, String description, BigDecimal amount, String status) {
        static TransactionDto of(BankTransaction t) {
            return new TransactionDto(t.getId(), t.getValueDate(), t.getBankReference(), t.getDescription(), t.getAmount(), t.getStatus());
        }
    }

    private final TreasuryDashboardService dashboard;
    private final StatementService statements;

    public TreasuryApiController(TreasuryDashboardService dashboard, StatementService statements) {
        this.dashboard = dashboard;
        this.statements = statements;
    }

    @GetMapping("/cash-position")
    public CashPositionDto cashPosition() {
        List<Position> positions = dashboard.positions();
        return new CashPositionDto(dashboard.totalBook(positions), positions.stream().map(PositionDto::of).toList());
    }

    @GetMapping("/bank-accounts/{id}/transactions")
    public List<TransactionDto> transactions(@PathVariable("id") Long id, @RequestParam(name = "status", required = false) String status) {
        return statements.search(new TransactionFilter(id, null, status, null, null), PageRequest.of(0, 200, Sort.by("valueDate").descending()))
                .getContent().stream().map(TransactionDto::of).toList();
    }
}
