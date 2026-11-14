package com.rollingstone.turfclub.gl.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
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
import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.domain.JournalStatus;
import com.rollingstone.turfclub.gl.form.JournalForm;
import com.rollingstone.turfclub.gl.service.AccountService;
import com.rollingstone.turfclub.gl.service.JournalFilter;
import com.rollingstone.turfclub.gl.service.JournalPostingService;
import com.rollingstone.turfclub.gl.service.JournalService;
import com.rollingstone.turfclub.gl.service.PeriodService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Journals: list, manual entry (DRAFT), post, reverse, delete draft. */
@Controller
@RequestMapping("/journals")
public class JournalController {

    private final JournalService service;
    private final JournalPostingService postingService;
    private final AccountService accountService;
    private final PeriodService periodService;
    private final LookupService lookups;
    private final GlDefaults defaults;
    private final ModuleAccess access;
    private final ExcelExporter excel;

    public JournalController(JournalService service, JournalPostingService postingService, AccountService accountService,
                             PeriodService periodService, LookupService lookups, GlDefaults defaults, ModuleAccess access,
                             ExcelExporter excel) {
        this.service = service;
        this.postingService = postingService;
        this.accountService = accountService;
        this.periodService = periodService;
        this.lookups = lookups;
        this.defaults = defaults;
        this.access = access;
        this.excel = excel;
    }

    @ModelAttribute("statuses")
    public JournalStatus[] statuses() {
        return JournalStatus.values();
    }

    @GetMapping
    public String list(@ModelAttribute("filter") JournalFilter filter,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("periods", periodService.periodsOf(defaults.entityId(filter.getEntityId())));
        return "gl/journals/list";
    }

    @GetMapping("/export")
    public void export(@ModelAttribute("filter") JournalFilter filter,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<Journal>> columns = List.of(
                ExcelColumn.of("Journal No", Journal::getJournalNo, 18),
                ExcelColumn.of("Date", Journal::getJournalDate, 12),
                ExcelColumn.of("Entity", (Journal j) -> j.getEntity().getCode(), 10),
                ExcelColumn.of("Period", (Journal j) -> j.getPeriod().getPeriodCode(), 10),
                ExcelColumn.of("Source Module", Journal::getSourceModule, 14),
                ExcelColumn.of("Source Reference", Journal::getSourceReference, 30),
                ExcelColumn.of("Currency", Journal::getCurrency, 10),
                ExcelColumn.of("Status", Journal::getStatus, 12),
                ExcelColumn.of("Posted At (UTC)", Journal::getPostedAt, 20),
                ExcelColumn.of("Created By", Journal::getCreatedBy, 18));
        excel.export(response, "journals", "Journals", columns, service.export(filter, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "entityId", required = false) Long entityId, Model model) {
        Long entity = defaults.entityId(entityId);
        return form(JournalForm.blank(entity, defaults.currency(entity, null)), null, model);
    }

    @GetMapping("/{id}")
    public String show(@PathVariable("id") Long id, Model model) {
        Journal journal = service.get(id);
        if (journal.isDraft() && access.canManage()) {
            return form(JournalForm.from(journal), journal, model);
        }
        model.addAttribute("journal", journal);
        model.addAttribute("reversal", service.findReversalOf(id));
        model.addAttribute("reversalOf", journal.getReversalOf() == null ? null : service.get(journal.getReversalOf().getId()));
        model.addAttribute("today", LocalDate.now());
        return "gl/journals/view";
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") JournalForm form, BindingResult binding,
                       @RequestParam(name = "postAfterSave", defaultValue = "false") boolean postAfterSave,
                       Model model, RedirectAttributes redirect) {
        service.validateLines(form).forEach(message -> binding.reject("lines", message));
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        Journal saved;
        try {
            saved = service.saveManual(form);
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        if (postAfterSave) {
            try {
                postingService.post(saved.getId());
                redirect.addFlashAttribute("success", "Journal " + saved.getJournalNo() + " posted");
            } catch (DataAccessException ex) {
                redirect.addFlashAttribute("error", "Saved as DRAFT but not posted: " + DbErrors.friendlyMessage(ex));
            }
        } else {
            redirect.addFlashAttribute("success", "Journal " + saved.getJournalNo() + " saved as DRAFT");
        }
        return "redirect:/journals/" + saved.getId();
    }

    @PostMapping("/{id}/post")
    public String post(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            postingService.post(id);
            redirect.addFlashAttribute("success", "Journal posted");
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/journals/" + id;
    }

    @PostMapping("/{id}/reverse")
    public String reverse(@PathVariable("id") Long id,
                          @RequestParam(name = "reversalDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reversalDate,
                          RedirectAttributes redirect) {
        Journal journal = service.get(id);
        try {
            Long reversalId = postingService.reverse(id, journal.getEntity().getId(), reversalDate);
            redirect.addFlashAttribute("success", "Journal " + journal.getJournalNo() + " reversed");
            return "redirect:/journals/" + reversalId;
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/journals/" + id;
        }
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            service.deleteDraft(id);
            redirect.addFlashAttribute("success", "Draft journal deleted");
            return "redirect:/journals";
        } catch (DataAccessException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/journals/" + id;
        }
    }

    private String form(JournalForm form, Journal journal, Model model) {
        form.padRows();
        model.addAttribute("form", form);
        model.addAttribute("journal", journal);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("accounts", accountService.postingAccounts(form.getEntityId()));
        return "gl/journals/form";
    }
}
