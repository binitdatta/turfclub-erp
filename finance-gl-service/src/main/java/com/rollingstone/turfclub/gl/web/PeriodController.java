package com.rollingstone.turfclub.gl.web;

import java.time.LocalDate;
import java.util.HashMap;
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

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.gl.domain.FiscalPeriod;
import com.rollingstone.turfclub.gl.domain.PeriodStatus;
import com.rollingstone.turfclub.gl.form.PeriodForm;
import com.rollingstone.turfclub.gl.service.PeriodService;

import jakarta.validation.Valid;

/** Fiscal periods with open / soft-close / close / reopen. */
@Controller
@RequestMapping("/periods")
public class PeriodController {

    private final PeriodService service;
    private final LookupService lookups;
    private final GlDefaults defaults;
    private final ModuleAccess access;

    public PeriodController(PeriodService service, LookupService lookups, GlDefaults defaults, ModuleAccess access) {
        this.service = service;
        this.lookups = lookups;
        this.defaults = defaults;
        this.access = access;
    }

    @GetMapping
    public String list(@RequestParam(name = "entityId", required = false) Long entityId, Model model) {
        Long selected = defaults.entityId(entityId);
        List<FiscalPeriod> periods = service.periodsOf(selected);
        Map<Long, Long> journalCounts = new HashMap<>();
        for (FiscalPeriod p : periods) {
            journalCounts.put(p.getId(), service.journalCount(p.getId()));
        }
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("entityId", selected);
        model.addAttribute("periods", periods);
        model.addAttribute("journalCounts", journalCounts);
        model.addAttribute("nextYear", LocalDate.now().getYear() + 1);
        return "gl/periods/list";
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "entityId", required = false) Long entityId, Model model) {
        PeriodForm form = new PeriodForm();
        form.setEntityId(defaults.entityId(entityId));
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        FiscalPeriod period = service.get(id);
        return form(PeriodForm.from(period), period, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") PeriodForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            FiscalPeriod saved = service.save(form);
            redirect.addFlashAttribute("success", "Period " + saved.getPeriodCode() + " saved");
            return "redirect:/periods?entityId=" + form.getEntityId();
        } catch (DataAccessException | IllegalArgumentException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    @PostMapping("/{id}/status")
    public String changeStatus(@PathVariable("id") Long id, @RequestParam(name = "target") PeriodStatus target,
                               RedirectAttributes redirect) {
        FiscalPeriod period = service.get(id);
        try {
            service.changeStatus(id, target, access.isAdmin());
            redirect.addFlashAttribute("success", "Period " + period.getPeriodCode() + " is now " + target);
        } catch (DataAccessException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/periods?entityId=" + period.getEntity().getId();
    }

    @PostMapping("/generate")
    public String generate(@RequestParam(name = "entityId") Long entityId, @RequestParam(name = "year") int year,
                           RedirectAttributes redirect) {
        try {
            int created = service.generateYear(entityId, year);
            redirect.addFlashAttribute("success", created == 0
                    ? "All months of " + year + " already exist" : "Created " + created + " periods for " + year);
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/periods?entityId=" + entityId;
    }

    private String form(PeriodForm form, FiscalPeriod period, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("period", period);
        model.addAttribute("entities", lookups.legalEntities());
        return "gl/periods/form";
    }
}
