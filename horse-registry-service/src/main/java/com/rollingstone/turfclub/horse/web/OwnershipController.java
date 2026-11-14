package com.rollingstone.turfclub.horse.web;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.form.OwnershipForm;
import com.rollingstone.turfclub.horse.service.HorseService;
import com.rollingstone.turfclub.horse.service.OwnershipService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Ownership structure entry per horse, and the ownership register across all horses. */
@Controller
public class OwnershipController {

    private final OwnershipService service;
    private final HorseService horseService;
    private final ExcelExporter excel;

    public OwnershipController(OwnershipService service, HorseService horseService, ExcelExporter excel) {
        this.service = service;
        this.horseService = horseService;
        this.excel = excel;
    }

    @GetMapping("/horses/{id}/ownership/new")
    public String newStructure(@PathVariable("id") Long id, Model model) {
        Horse horse = horseService.get(id);
        return form(horse, service.newForm(horse), model);
    }

    @PostMapping("/horses/{id}/ownership")
    public String saveStructure(@PathVariable("id") Long id, @Valid @ModelAttribute("form") OwnershipForm form,
                                BindingResult binding, Model model, RedirectAttributes redirect) {
        Horse horse = horseService.get(id);
        if (binding.hasErrors()) {
            form.padTo(4);
            return form(horse, form, model);
        }
        try {
            List<HorseOwnership> saved = service.saveStructure(id, form);
            redirect.addFlashAttribute("success", "Ownership of " + horse.getLabel() + " from " + form.getEffectiveFrom()
                    + " saved (" + saved.size() + " owner" + (saved.size() == 1 ? "" : "s") + ")");
            return "redirect:/horses/" + id + "?tab=ownership";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            form.padTo(4);
            return form(horse, form, model);
        }
    }

    @GetMapping("/ownership")
    public String register(@RequestParam(name = "q", required = false) String q,
                           @RequestParam(name = "current", required = false, defaultValue = "true") Boolean current,
                           @PageableDefault(size = 50, sort = "horse.registeredName") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, current, pageable));
        model.addAttribute("q", q);
        model.addAttribute("current", current);
        model.addAttribute("today", HorseService.todayUtc());
        return "horse/ownership/list";
    }

    @GetMapping("/ownership/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "current", required = false, defaultValue = "true") Boolean current,
                       @PageableDefault(sort = "horse.registeredName") Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<HorseOwnership>> columns = List.of(
                ExcelColumn.of("Registration No", (HorseOwnership o) -> o.getHorse().getRegistrationNo(), 16),
                ExcelColumn.of("Horse", (HorseOwnership o) -> o.getHorse().getRegisteredName(), 26),
                ExcelColumn.of("Horse Status", (HorseOwnership o) -> o.getHorse().getStatus(), 12),
                ExcelColumn.of("Owner", (HorseOwnership o) -> o.getOwner().getDisplayName(), 30),
                ExcelColumn.of("Owner Ref", (HorseOwnership o) -> o.getOwner().getExternalRef(), 12),
                ExcelColumn.of("Share %", HorseOwnership::getOwnershipPct, 10),
                ExcelColumn.of("Effective From", HorseOwnership::getEffectiveFrom, 14),
                ExcelColumn.of("Effective To", HorseOwnership::getEffectiveTo, 14),
                ExcelColumn.of("Updated By", HorseOwnership::getUpdatedBy, 16));
        excel.export(response, "horse-ownership", "Ownership Register", columns, service.export(q, current, pageable.getSort()));
    }

    private String form(Horse horse, OwnershipForm form, Model model) {
        model.addAttribute("horse", horse);
        model.addAttribute("form", form);
        model.addAttribute("current", service.inForce(horse.getId(), HorseService.todayUtc()));
        return "horse/ownership/form";
    }
}
