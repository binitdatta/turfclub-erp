package com.rollingstone.turfclub.common.refdata;

import java.io.IOException;
import java.util.List;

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

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * Key/value reference data maintenance, available in every service under /admin/reference-data.
 * Read = module VIEW role, changes = module MANAGE role (enforced by the shared security chain).
 */
@Controller
@RequestMapping("/admin/reference-data")
public class RefDataController {

    private final RefDataService service;
    private final ExcelExporter excelExporter;
    private final TurfClubProperties properties;

    public RefDataController(RefDataService service, ExcelExporter excelExporter, TurfClubProperties properties) {
        this.service = service;
        this.excelExporter = excelExporter;
        this.properties = properties;
    }

    @GetMapping
    public String domains(@RequestParam(name = "module", required = false) String module, Model model) {
        List<RefDomain> domains = service.visibleDomains(module);
        model.addAttribute("domains", domains);
        model.addAttribute("module", module);
        model.addAttribute("central", service.isCentralAdmin());
        model.addAttribute("modules", properties.getModules());
        return "common/refdata/domains";
    }

    @GetMapping("/export")
    public void exportAll(@RequestParam(name = "module", required = false) String module,
                          HttpServletResponse response) throws IOException {
        List<RefValue> values = service.valuesOf(service.visibleDomains(module));
        excelExporter.export(response, "reference-data", "Reference Data", valueColumns(), values);
    }

    @GetMapping("/new")
    public String newDomain(Model model) {
        RefDomainForm form = new RefDomainForm();
        form.setModuleCode(properties.getModule().getCode());
        return domainForm(form, model);
    }

    @PostMapping
    public String createDomain(@Valid @ModelAttribute("form") RefDomainForm form, BindingResult binding,
                               Model model, RedirectAttributes redirect) {
        return saveDomain(form, binding, model, redirect);
    }

    @GetMapping("/{id}")
    public String domain(@PathVariable("id") Long id, Model model) {
        RefDomain domain = service.domain(id);
        model.addAttribute("domain", domain);
        model.addAttribute("values", service.values(id));
        return "common/refdata/values";
    }

    @GetMapping("/{id}/export")
    public void exportDomain(@PathVariable("id") Long id, HttpServletResponse response) throws IOException {
        RefDomain domain = service.domain(id);
        excelExporter.export(response, "ref-" + domain.getDomainCode().toLowerCase(), domain.getName(),
                valueColumns(), service.values(id));
    }

    @GetMapping("/{id}/edit")
    public String editDomain(@PathVariable("id") Long id, Model model) {
        return domainForm(RefDomainForm.from(service.domain(id)), model);
    }

    @PostMapping("/{id}")
    public String updateDomain(@PathVariable("id") Long id, @Valid @ModelAttribute("form") RefDomainForm form,
                               BindingResult binding, Model model, RedirectAttributes redirect) {
        form.setId(id);
        return saveDomain(form, binding, model, redirect);
    }

    @GetMapping("/{id}/values/new")
    public String newValue(@PathVariable("id") Long id, Model model) {
        RefValueForm form = new RefValueForm();
        form.setSortOrder((int) (service.valueCount(id) + 1) * 10);
        return valueForm(service.domain(id), form, model);
    }

    @GetMapping("/{id}/values/{valueId}/edit")
    public String editValue(@PathVariable("id") Long id, @PathVariable("valueId") Long valueId, Model model) {
        return valueForm(service.domain(id), RefValueForm.from(service.value(id, valueId)), model);
    }

    @PostMapping("/{id}/values")
    public String saveValue(@PathVariable("id") Long id, @Valid @ModelAttribute("form") RefValueForm form,
                            BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return valueForm(service.domain(id), form, model);
        }
        try {
            RefValue saved = service.saveValue(id, form);
            redirect.addFlashAttribute("success", "Saved value " + saved.getValueKey());
            return "redirect:/admin/reference-data/" + id;
        } catch (DataAccessException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return valueForm(service.domain(id), form, model);
        }
    }

    @PostMapping("/{id}/values/{valueId}/delete")
    public String deleteValue(@PathVariable("id") Long id, @PathVariable("valueId") Long valueId,
                              RedirectAttributes redirect) {
        try {
            service.deleteValue(id, valueId);
            redirect.addFlashAttribute("success", "Value deleted");
        } catch (DataAccessException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/admin/reference-data/" + id;
    }

    private String saveDomain(RefDomainForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return domainForm(form, model);
        }
        try {
            RefDomain saved = service.saveDomain(form);
            redirect.addFlashAttribute("success", "Saved domain " + saved.getDomainCode());
            return "redirect:/admin/reference-data/" + saved.getId();
        } catch (DataAccessException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return domainForm(form, model);
        }
    }

    private String domainForm(RefDomainForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("central", service.isCentralAdmin());
        model.addAttribute("modules", properties.getModules());
        return "common/refdata/domain-form";
    }

    private String valueForm(RefDomain domain, RefValueForm form, Model model) {
        model.addAttribute("domain", domain);
        model.addAttribute("form", form);
        return "common/refdata/value-form";
    }

    private static List<ExcelColumn<RefValue>> valueColumns() {
        return List.of(
                ExcelColumn.of("Module", (RefValue v) -> v.getDomain().getModuleCode(), 14),
                ExcelColumn.of("Domain", (RefValue v) -> v.getDomain().getDomainCode(), 26),
                ExcelColumn.of("Key", RefValue::getValueKey, 22),
                ExcelColumn.of("Label", RefValue::getValueLabel, 40),
                ExcelColumn.of("Sort", RefValue::getSortOrder, 8),
                ExcelColumn.of("Active", RefValue::getActive, 8),
                ExcelColumn.of("Updated By", RefValue::getUpdatedBy, 18),
                ExcelColumn.of("Updated At", RefValue::getUpdatedAt, 20));
    }
}
