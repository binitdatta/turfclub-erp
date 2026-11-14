package com.rollingstone.turfclub.core.web;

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
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.core.domain.Venue;
import com.rollingstone.turfclub.core.form.VenueForm;
import com.rollingstone.turfclub.core.service.LegalEntityService;
import com.rollingstone.turfclub.core.service.VenueService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/venues")
public class VenueController {

    private final VenueService service;
    private final LegalEntityService legalEntityService;
    private final ExcelExporter excel;

    public VenueController(VenueService service, LegalEntityService legalEntityService, ExcelExporter excel) {
        this.service = service;
        this.legalEntityService = legalEntityService;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @PageableDefault(size = 20, sort = "code") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, entityId, pageable));
        model.addAttribute("q", q);
        model.addAttribute("entityId", entityId);
        model.addAttribute("entities", legalEntityService.all());
        return "core/venues/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "entityId", required = false) Long entityId,
                       @PageableDefault(sort = "code") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Venue>> columns = List.of(
                ExcelColumn.of("Code", Venue::getCode, 12),
                ExcelColumn.of("Name", Venue::getName, 36),
                ExcelColumn.of("Legal Entity", (Venue v) -> v.getEntity().getCode(), 14),
                ExcelColumn.of("Time Zone", Venue::getTimezoneName, 22),
                ExcelColumn.of("Address", Venue::getAddress, 50),
                ExcelColumn.of("Updated At", Venue::getUpdatedAt, 20));
        excel.export(response, "venues", "Venues", columns, service.export(q, entityId, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        VenueForm form = new VenueForm();
        form.setTimezoneName("America/Chicago");
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        Venue venue = service.get(id);
        return form(VenueForm.from(venue), venue, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") VenueForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (form.getTimezoneName() != null && !VenueService.isValidZone(form.getTimezoneName())) {
            binding.rejectValue("timezoneName", "zone", "Not a valid IANA time zone (e.g. America/Chicago)");
        }
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            Venue saved = service.save(form);
            redirect.addFlashAttribute("success", "Venue " + saved.getCode() + " saved");
            return "redirect:/venues/" + saved.getId();
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(VenueForm form, Venue venue, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("venue", venue);
        model.addAttribute("entities", legalEntityService.all());
        return "core/venues/form";
    }
}
