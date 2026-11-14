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
import com.rollingstone.turfclub.gl.domain.PostingRule;
import com.rollingstone.turfclub.gl.form.PostingRuleForm;
import com.rollingstone.turfclub.gl.service.AccountService;
import com.rollingstone.turfclub.gl.service.PostingRuleService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Posting rules: which accounts an accounting event from a module debits and credits. */
@Controller
@RequestMapping("/posting-rules")
public class PostingRuleController {

    private final PostingRuleService service;
    private final AccountService accountService;
    private final LookupService lookups;
    private final GlDefaults defaults;
    private final ExcelExporter excel;

    public PostingRuleController(PostingRuleService service, AccountService accountService, LookupService lookups,
                                 GlDefaults defaults, ExcelExporter excel) {
        this.service = service;
        this.accountService = accountService;
        this.lookups = lookups;
        this.defaults = defaults;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "module", required = false) String module,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(size = 50, sort = {"sourceModule", "eventCode"}) Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, entityId, module, active, pageable));
        model.addAttribute("q", q);
        model.addAttribute("entityId", entityId);
        model.addAttribute("module", module);
        model.addAttribute("active", active);
        model.addAttribute("entities", lookups.legalEntities());
        return "gl/rules/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @RequestParam(name = "module", required = false) String module,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(sort = {"sourceModule", "eventCode"}) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<PostingRule>> columns = List.of(
                ExcelColumn.of("Entity", (PostingRule r) -> r.getEntity().getCode(), 10),
                ExcelColumn.of("Source Module", PostingRule::getSourceModule, 16),
                ExcelColumn.of("Event Code", PostingRule::getEventCode, 28),
                ExcelColumn.of("Debit Account", (PostingRule r) -> r.getDebitAccount().getLabel(), 36),
                ExcelColumn.of("Credit Account", (PostingRule r) -> r.getCreditAccount().getLabel(), 36),
                ExcelColumn.of("Active", PostingRule::getActive, 10));
        excel.export(response, "posting-rules", "Posting Rules", columns,
                service.export(q, entityId, module, active, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "entityId", required = false) Long entityId, Model model) {
        PostingRuleForm form = new PostingRuleForm();
        form.setEntityId(defaults.entityId(entityId));
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        PostingRule rule = service.get(id);
        return form(PostingRuleForm.from(rule), rule, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") PostingRuleForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            PostingRule saved = service.save(form);
            redirect.addFlashAttribute("success", "Posting rule " + saved.getSourceModule() + " / " + saved.getEventCode() + " saved");
            return "redirect:/posting-rules";
        } catch (DataAccessException | IllegalArgumentException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(PostingRuleForm form, PostingRule rule, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("rule", rule);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("accounts", accountService.postingAccounts(form.getEntityId()));
        return "gl/rules/form";
    }
}
