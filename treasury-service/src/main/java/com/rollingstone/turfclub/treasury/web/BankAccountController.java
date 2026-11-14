package com.rollingstone.turfclub.treasury.web;

import java.io.IOException;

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
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.treasury.domain.BankAccount;
import com.rollingstone.turfclub.treasury.form.BankAccountForm;
import com.rollingstone.turfclub.treasury.form.TransactionForm;
import com.rollingstone.turfclub.treasury.service.BankAccountService;
import com.rollingstone.turfclub.treasury.service.ReconciliationService;
import com.rollingstone.turfclub.treasury.service.StatementService;
import com.rollingstone.turfclub.treasury.service.StatementService.ImportResult;
import com.rollingstone.turfclub.treasury.service.TreasurySettings;

import jakarta.validation.Valid;

/** Bank accounts: list, maintenance, account page with the latest statement lines, statement upload and manual lines. */
@Controller
@RequestMapping("/accounts")
public class BankAccountController {

    private final BankAccountService service;
    private final StatementService statements;
    private final ReconciliationService reconciliations;
    private final TreasurySettings settings;

    public BankAccountController(BankAccountService service, StatementService statements, ReconciliationService reconciliations,
                                 TreasurySettings settings) {
        this.service = service;
        this.statements = statements;
        this.reconciliations = reconciliations;
        this.settings = settings;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("accounts", service.all());
        return "treasury/accounts/list";
    }

    @GetMapping("/new")
    public String create(Model model) {
        return form(new BankAccountForm(), null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        BankAccount b = service.get(id);
        return form(BankAccountForm.from(b), b, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") BankAccountForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        BankAccount existing = form.getId() == null ? null : service.get(form.getId());
        if (binding.hasErrors()) {
            return form(form, existing, model);
        }
        try {
            BankAccount b = service.save(form);
            redirect.addFlashAttribute("success", b.getLabel() + " saved.");
            return "redirect:/accounts/" + b.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, existing, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        BankAccount b = service.get(id);
        model.addAttribute("account", b);
        model.addAttribute("book", service.bookBalance(b));
        model.addAttribute("transactions", statements.recent(id));
        model.addAttribute("unmatched", statements.countUnmatched(id));
        model.addAttribute("lastStatement", reconciliations.lastStatementDate(id));
        model.addAttribute("lastClosing", reconciliations.lastClosing(id));
        TransactionForm tf = new TransactionForm();
        tf.setValueDate(settings.today());
        model.addAttribute("transactionForm", tf);
        return "treasury/accounts/view";
    }

    @PostMapping("/{id}/transactions")
    public String add(@PathVariable("id") Long id, @Valid @ModelAttribute("transactionForm") TransactionForm form, BindingResult binding,
                      RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter the date, the bank's reference and the amount (negative for money out).");
            return "redirect:/accounts/" + id;
        }
        try {
            statements.add(id, form);
            redirect.addFlashAttribute("success", "Statement line " + form.getBankReference() + " added.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/accounts/" + id;
    }

    @PostMapping("/{id}/import")
    public String importFile(@PathVariable("id") Long id, @RequestParam("file") MultipartFile file, RedirectAttributes redirect) {
        try {
            ImportResult r = statements.importFile(id, file);
            String text = r.imported() + " line(s) imported, " + r.duplicates() + " already there";
            if (r.errors().isEmpty()) {
                redirect.addFlashAttribute("success", text + ".");
            } else {
                redirect.addFlashAttribute("warning", text + "; not imported: " + String.join("; ", r.errors().stream().limit(10).toList()));
            }
        } catch (IOException ex) {
            redirect.addFlashAttribute("error", "The file could not be read: " + ex.getMessage());
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/accounts/" + id;
    }

    private String form(BankAccountForm form, BankAccount account, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("account", account);
        model.addAttribute("glAccounts", service.cashAccounts(account));
        return "treasury/accounts/form";
    }
}
