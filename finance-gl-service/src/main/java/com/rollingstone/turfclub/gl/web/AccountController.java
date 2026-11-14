package com.rollingstone.turfclub.gl.web;

import java.io.IOException;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.gl.domain.AccountType;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.form.AccountForm;
import com.rollingstone.turfclub.gl.service.AccountService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Chart of accounts. */
@Controller
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService service;
    private final LookupService lookups;
    private final GlDefaults defaults;
    private final ExcelExporter excel;

    public AccountController(AccountService service, LookupService lookups, GlDefaults defaults, ExcelExporter excel) {
        this.service = service;
        this.lookups = lookups;
        this.defaults = defaults;
        this.excel = excel;
    }

    @ModelAttribute("accountTypes")
    public AccountType[] accountTypes() {
        return AccountType.values();
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "type", required = false) AccountType type,
                       @RequestParam(name = "posting", required = false) Boolean posting,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(size = 50, sort = "accountCode") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, entityId, type, posting, active, pageable));
        model.addAttribute("q", q);
        model.addAttribute("entityId", entityId);
        model.addAttribute("type", type);
        model.addAttribute("posting", posting);
        model.addAttribute("active", active);
        model.addAttribute("entities", lookups.legalEntities());
        return "gl/accounts/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "type", required = false) AccountType type,
                       @RequestParam(name = "posting", required = false) Boolean posting,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(sort = "accountCode") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<GlAccount>> columns = List.of(
                ExcelColumn.of("Entity", (GlAccount a) -> a.getEntity().getCode(), 10),
                ExcelColumn.of("Account Code", GlAccount::getAccountCode, 14),
                ExcelColumn.of("Name", GlAccount::getName, 40),
                ExcelColumn.of("Type", GlAccount::getAccountType, 12),
                ExcelColumn.of("Parent", (GlAccount a) -> a.getParent() == null ? null : a.getParent().getAccountCode(), 10),
                ExcelColumn.of("Posting", GlAccount::getAllowPosting, 10),
                ExcelColumn.of("Active", GlAccount::getActive, 10));
        excel.export(response, "chart-of-accounts", "Chart of Accounts", columns,
                service.export(q, entityId, type, posting, active, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "entityId", required = false) Long entityId, Model model) {
        AccountForm form = new AccountForm();
        form.setEntityId(defaults.entityId(entityId));
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        GlAccount account = service.get(id);
        return form(AccountForm.from(account), account, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") AccountForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            GlAccount saved = service.save(form);
            redirect.addFlashAttribute("success", "Account " + saved.getAccountCode() + " saved");
            return "redirect:/accounts/" + saved.getId();
        } catch (DataAccessException | IllegalArgumentException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(AccountForm form, GlAccount account, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("account", account);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("parents", service.headerAccounts(form.getEntityId()));
        return "gl/accounts/form";
    }
}
