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
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.core.domain.LegalEntity;
import com.rollingstone.turfclub.core.form.LegalEntityForm;
import com.rollingstone.turfclub.core.service.LegalEntityService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/legal-entities")
public class LegalEntityController {

    private final LegalEntityService service;
    private final RefDataService ref;
    private final ExcelExporter excel;

    public LegalEntityController(LegalEntityService service, RefDataService ref, ExcelExporter excel) {
        this.service = service;
        this.ref = ref;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(size = 20, sort = "code") Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, active, pageable));
        model.addAttribute("q", q);
        model.addAttribute("active", active);
        return "core/legal-entities/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "active", required = false) Boolean active,
                       @PageableDefault(sort = "code") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<LegalEntity>> columns = List.of(
                ExcelColumn.of("Code", LegalEntity::getCode, 14),
                ExcelColumn.of("Name", LegalEntity::getName, 40),
                ExcelColumn.of("Tax Identifier", LegalEntity::getTaxIdentifier, 20),
                ExcelColumn.of("Base Currency", LegalEntity::getBaseCurrency, 14),
                ExcelColumn.of("Active", LegalEntity::getActive, 10),
                ExcelColumn.of("Updated By", LegalEntity::getUpdatedBy, 18),
                ExcelColumn.of("Updated At", LegalEntity::getUpdatedAt, 20));
        excel.export(response, "legal-entities", "Legal Entities", columns, service.export(q, active, pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        return form(new LegalEntityForm(), null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        LegalEntity entity = service.get(id);
        return form(LegalEntityForm.from(entity), entity, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") LegalEntityForm form, BindingResult binding,
                       Model model, RedirectAttributes redirect) {
        if (!ref.isValidKey("CURRENCY", form.getBaseCurrency())) {
            binding.rejectValue("baseCurrency", "ref", "Choose a currency from the CURRENCY reference list");
        }
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            LegalEntity saved = service.save(form);
            redirect.addFlashAttribute("success", "Legal entity " + saved.getCode() + " saved");
            return "redirect:/legal-entities/" + saved.getId();
        } catch (DataAccessException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(LegalEntityForm form, LegalEntity entity, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("entity", entity);
        return "core/legal-entities/form";
    }
}
