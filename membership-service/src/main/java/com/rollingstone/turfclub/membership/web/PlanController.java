package com.rollingstone.turfclub.membership.web;

import java.io.IOException;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.membership.domain.MembershipPlan;
import com.rollingstone.turfclub.membership.form.PlanForm;
import com.rollingstone.turfclub.membership.service.PlanService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Membership plans: list, export, new / edit. */
@Controller
@RequestMapping("/plans")
public class PlanController {

    private final PlanService service;
    private final LookupService lookups;
    private final ExcelExporter excel;

    public PlanController(PlanService service, LookupService lookups, ExcelExporter excel) {
        this.service = service;
        this.lookups = lookups;
        this.excel = excel;
    }

    @GetMapping
    public String list(Model model) {
        List<MembershipPlan> plans = service.all();
        Map<Long, Long> counts = new HashMap<>();
        for (MembershipPlan p : plans) {
            counts.put(p.getId(), service.liveMembers(p.getId()));
        }
        model.addAttribute("plans", plans);
        model.addAttribute("counts", counts);
        return "membership/plans/list";
    }

    @GetMapping("/export")
    public void export(HttpServletResponse response) throws IOException {
        List<ExcelColumn<MembershipPlan>> columns = List.of(
                ExcelColumn.of("Entity", (MembershipPlan p) -> p.getEntity().getCode(), 10),
                ExcelColumn.of("Code", MembershipPlan::getCode, 12),
                ExcelColumn.of("Name", MembershipPlan::getName, 30),
                ExcelColumn.of("Annual Fee", MembershipPlan::getAnnualFee, 13),
                ExcelColumn.of("Currency", MembershipPlan::getCurrency, 9),
                ExcelColumn.of("Max Guests", MembershipPlan::getMaxGuests, 11),
                ExcelColumn.of("Updated By", MembershipPlan::getUpdatedBy, 16),
                ExcelColumn.of("Updated At", MembershipPlan::getUpdatedAt, 18));
        excel.export(response, "membership-plans", "Membership Plans", columns, service.all());
    }

    @GetMapping("/new")
    public String create(Model model) {
        PlanForm form = new PlanForm();
        form.setEntityId(lookups.defaultEntity().getId());
        form.setCurrency(lookups.defaultEntity().getBaseCurrency());
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        MembershipPlan plan = service.get(id);
        return form(PlanForm.from(plan), plan, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") PlanForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            MembershipPlan plan = service.save(form);
            redirect.addFlashAttribute("success", "Plan " + plan.getCode() + " saved.");
            return "redirect:/plans";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(PlanForm form, MembershipPlan plan, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("plan", plan);
        model.addAttribute("entities", lookups.legalEntities());
        return "membership/plans/form";
    }
}
