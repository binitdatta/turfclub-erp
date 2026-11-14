package com.rollingstone.turfclub.gl.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.service.AccountService;
import com.rollingstone.turfclub.gl.service.LedgerRow;
import com.rollingstone.turfclub.gl.service.ReportService;
import com.rollingstone.turfclub.gl.service.TrialBalanceRow;

import jakarta.servlet.http.HttpServletResponse;

/** Trial balance and account ledger (both exportable). */
@Controller
@RequestMapping("/reports")
public class ReportController {

    private final ReportService reports;
    private final AccountService accountService;
    private final LookupService lookups;
    private final GlDefaults defaults;
    private final ExcelExporter excel;

    public ReportController(ReportService reports, AccountService accountService, LookupService lookups,
                            GlDefaults defaults, ExcelExporter excel) {
        this.reports = reports;
        this.accountService = accountService;
        this.lookups = lookups;
        this.defaults = defaults;
        this.excel = excel;
    }

    @GetMapping("/trial-balance")
    public String trialBalance(@RequestParam(name = "entityId", required = false) Long entityId,
                               @RequestParam(name = "currency", required = false) String currency,
                               @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               Model model) {
        Long entity = defaults.entityId(entityId);
        String ccy = defaults.currency(entity, currency);
        LocalDate end = to == null ? LocalDate.now() : to;
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("entityId", entity);
        model.addAttribute("currency", ccy);
        model.addAttribute("currencies", reports.currencies(entity));
        model.addAttribute("from", from);
        model.addAttribute("to", end);
        model.addAttribute("tb", entity == null ? null : reports.trialBalance(entity, ccy, from, end));
        return "gl/reports/trial-balance";
    }

    @GetMapping("/trial-balance/export")
    public void exportTrialBalance(@RequestParam(name = "entityId", required = false) Long entityId,
                                   @RequestParam(name = "currency", required = false) String currency,
                                   @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   HttpServletResponse response) throws IOException {
        Long entity = defaults.entityId(entityId);
        String ccy = defaults.currency(entity, currency);
        ReportService.TrialBalance tb = reports.trialBalance(entity, ccy, from, to);
        List<TrialBalanceRow> rows = new ArrayList<>(tb.rows());
        rows.add(new TrialBalanceRow(null, "TOTAL", "", "", tb.totalDebit(), tb.totalCredit()));
        List<ExcelColumn<TrialBalanceRow>> columns = List.of(
                ExcelColumn.of("Account", TrialBalanceRow::accountCode, 12),
                ExcelColumn.of("Name", TrialBalanceRow::accountName, 36),
                ExcelColumn.of("Type", TrialBalanceRow::accountType, 12),
                ExcelColumn.of("Total Debits", TrialBalanceRow::debit, 16),
                ExcelColumn.of("Total Credits", TrialBalanceRow::credit, 16),
                ExcelColumn.of("Debit Balance", TrialBalanceRow::debitBalance, 16),
                ExcelColumn.of("Credit Balance", TrialBalanceRow::creditBalance, 16));
        String title = "Trial Balance " + ccy + " " + (from == null ? "inception" : from) + " to " + (to == null ? LocalDate.now() : to);
        excel.export(response, "trial-balance", title, columns, rows);
    }

    @GetMapping("/ledger")
    public String ledger(@RequestParam(name = "accountId", required = false) Long accountId,
                         @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         Model model) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        model.addAttribute("accounts", accountService.postingAccounts(null));
        model.addAttribute("accountId", accountId);
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        if (accountId != null) {
            GlAccount account = accountService.get(accountId);
            model.addAttribute("account", account);
            model.addAttribute("ledger", reports.ledger(accountId, start, end));
        }
        return "gl/reports/ledger";
    }

    @GetMapping("/ledger/export")
    public void exportLedger(@RequestParam(name = "accountId") Long accountId,
                             @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                             HttpServletResponse response) throws IOException {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now() : to;
        GlAccount account = accountService.get(accountId);
        ReportService.Ledger ledger = reports.ledger(accountId, start, end);
        List<LedgerRow> rows = new ArrayList<>();
        rows.add(new LedgerRow(null, "OPENING", start, null, null, "Opening balance", BigDecimal.ZERO, BigDecimal.ZERO, ledger.opening()));
        rows.addAll(ledger.rows());
        List<ExcelColumn<LedgerRow>> columns = List.of(
                ExcelColumn.of("Date", LedgerRow::journalDate, 12),
                ExcelColumn.of("Journal No", LedgerRow::journalNo, 18),
                ExcelColumn.of("Source", LedgerRow::sourceModule, 12),
                ExcelColumn.of("Reference", LedgerRow::sourceReference, 28),
                ExcelColumn.of("Description", LedgerRow::description, 36),
                ExcelColumn.of("Debit", LedgerRow::debit, 14),
                ExcelColumn.of("Credit", LedgerRow::credit, 14),
                ExcelColumn.of("Balance", LedgerRow::runningBalance, 16));
        excel.export(response, "ledger-" + account.getAccountCode(), "Ledger " + account.getLabel(), columns, rows);
    }
}
