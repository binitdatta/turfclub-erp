package com.rollingstone.turfclub.treasury.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.treasury.domain.BankReconciliation;
import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.domain.JournalLineRef;
import com.rollingstone.turfclub.treasury.domain.ReconciliationLine;
import com.rollingstone.turfclub.treasury.form.ReconciliationForm;
import com.rollingstone.turfclub.treasury.service.BankAccountService;
import com.rollingstone.turfclub.treasury.service.ReconciliationService;
import com.rollingstone.turfclub.treasury.service.ReconciliationService.AutoResult;
import com.rollingstone.turfclub.treasury.service.TreasurySettings;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/reconciliations")
public class ReconciliationController {

    private final ReconciliationService service;
    private final BankAccountService accounts;
    private final TreasurySettings settings;
    private final ExcelExporter excel;

    public ReconciliationController(ReconciliationService service, BankAccountService accounts, TreasurySettings settings,
                                    ExcelExporter excel) {
        this.service = service;
        this.accounts = accounts;
        this.settings = settings;
        this.excel = excel;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("reconciliations", service.all());
        model.addAttribute("accounts", accounts.active());
        ReconciliationForm form = new ReconciliationForm();
        form.setStatementDate(settings.today());
        model.addAttribute("form", form);
        return "treasury/reconciliations/list";
    }

    @PostMapping
    public String start(@Valid @ModelAttribute("form") ReconciliationForm form, BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the bank account, the statement date and the closing balance.");
            return "redirect:/reconciliations";
        }
        try {
            BankReconciliation r = service.start(form);
            redirect.addFlashAttribute("success", "Reconciliation of " + r.getStatementDate() + " started - auto-match, then match the rest.");
            return "redirect:/reconciliations/" + r.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/reconciliations";
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        BankReconciliation rec = service.get(id);
        List<BankTransaction> unmatched = service.unmatched(rec);
        Map<Long, List<JournalLineRef>> candidates = new LinkedHashMap<>();
        unmatched.forEach(t -> candidates.put(t.getId(), service.candidates(rec, t)));
        model.addAttribute("rec", rec);
        model.addAttribute("lines", service.lines(id));
        model.addAttribute("unmatched", unmatched);
        model.addAttribute("candidates", candidates);
        model.addAttribute("outstanding", service.outstanding(rec));
        model.addAttribute("summary", service.summary(rec));
        model.addAttribute("window", settings.matchWindowDays(rec.getBankAccount().getEntityId()));
        return "treasury/reconciliations/view";
    }

    @PostMapping("/{id}/balances")
    public String balances(@PathVariable("id") Long id, @RequestParam("versionNo") Long versionNo,
                           @RequestParam(name = "openingBalance", required = false) BigDecimal opening,
                           @RequestParam(name = "closingBalance", required = false) BigDecimal closing, RedirectAttributes redirect) {
        try {
            service.updateBalances(id, versionNo, opening, closing);
            redirect.addFlashAttribute("success", "Balances saved.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/reconciliations/" + id;
    }

    @PostMapping("/{id}/auto")
    public String auto(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            AutoResult r = service.autoMatch(id);
            redirect.addFlashAttribute(r.ambiguous() + r.noCandidate() == 0 ? "success" : "warning", r.matched() + " line(s) matched; "
                    + r.ambiguous() + " with several candidates and " + r.noCandidate() + " without a GL line - match or post them by hand.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/reconciliations/" + id;
    }

    @PostMapping("/{id}/match")
    public String match(@PathVariable("id") Long id, @RequestParam("transactionId") Long transactionId,
                        @RequestParam("journalLineId") Long journalLineId, RedirectAttributes redirect) {
        try {
            service.match(id, transactionId, journalLineId);
            redirect.addFlashAttribute("success", "Matched.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/reconciliations/" + id;
    }

    @PostMapping("/{id}/lines/{lineId}/delete")
    public String unmatch(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.unmatch(id, lineId);
            redirect.addFlashAttribute("success", "Match removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/reconciliations/" + id;
    }

    @PostMapping("/{id}/complete")
    public String complete(@PathVariable("id") Long id, @RequestParam("versionNo") Long versionNo, RedirectAttributes redirect) {
        try {
            BankReconciliation r = service.complete(id, versionNo);
            redirect.addFlashAttribute("success", "Statement of " + r.getStatementDate() + " reconciled - closing " + r.getClosingBalance() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/reconciliations/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            service.delete(id);
            redirect.addFlashAttribute("success", "Reconciliation deleted.");
            return "redirect:/reconciliations";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/reconciliations/" + id;
        }
    }

    @GetMapping("/{id}/export")
    public void export(@PathVariable("id") Long id, HttpServletResponse response) throws IOException {
        List<ExcelColumn<ReconciliationLine>> columns = List.of(
                ExcelColumn.of("Value Date", (ReconciliationLine l) -> l.getTransaction().getValueDate(), 12),
                ExcelColumn.of("Bank Reference", (ReconciliationLine l) -> l.getTransaction().getBankReference(), 22),
                ExcelColumn.of("Description", (ReconciliationLine l) -> l.getTransaction().getDescription(), 32),
                ExcelColumn.of("Amount", ReconciliationLine::getMatchedAmount, 13),
                ExcelColumn.of("Journal", (ReconciliationLine l) -> l.getJournalLine() == null ? "" : l.getJournalLine().getJournal().getJournalNo(), 18),
                ExcelColumn.of("Journal Date", (ReconciliationLine l) -> l.getJournalLine() == null ? null : l.getJournalLine().getJournal().getJournalDate(), 12),
                ExcelColumn.of("Source", (ReconciliationLine l) -> l.getJournalLine() == null ? "" : l.getJournalLine().getJournal().getSourceModule()
                        + " " + l.getJournalLine().getJournal().getSourceReference(), 26));
        excel.export(response, "bank-reconciliation-" + id, "Bank Reconciliation", columns, service.lines(id));
    }
}
