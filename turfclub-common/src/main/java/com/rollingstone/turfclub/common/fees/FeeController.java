package com.rollingstone.turfclub.common.fees;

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
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Fee schedule maintenance under /admin/fees (view = module VIEW, change = module MANAGE). */
@Controller
@RequestMapping("/admin/fees")
public class FeeController {

    private final FeeService service;
    private final LookupService lookups;
    private final ExcelExporter excel;
    private final TurfClubProperties properties;

    public FeeController(FeeService service, LookupService lookups, ExcelExporter excel, TurfClubProperties properties) {
        this.service = service;
        this.lookups = lookups;
        this.excel = excel;
        this.properties = properties;
    }

    @GetMapping
    public String list(@RequestParam(name = "module", required = false) String module, Model model) {
        model.addAttribute("fees", service.visibleFees(module));
        model.addAttribute("module", module);
        model.addAttribute("central", service.isCentralAdmin());
        model.addAttribute("modules", properties.getModules());
        return "common/fees/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "module", required = false) String module,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<FeeSchedule>> columns = List.of(
                ExcelColumn.of("Entity", (FeeSchedule f) -> f.getEntity().getCode(), 10),
                ExcelColumn.of("Module", FeeSchedule::getModuleCode, 14),
                ExcelColumn.of("Fee Code", FeeSchedule::getFeeCode, 24),
                ExcelColumn.of("Description", FeeSchedule::getDescription, 44),
                ExcelColumn.of("Currency", FeeSchedule::getCurrency, 10),
                ExcelColumn.of("Amount", FeeSchedule::getAmount, 14),
                ExcelColumn.of("Active", FeeSchedule::getActive, 8),
                ExcelColumn.of("Updated By", FeeSchedule::getUpdatedBy, 18),
                ExcelColumn.of("Updated At", FeeSchedule::getUpdatedAt, 20));
        excel.export(response, "fee-schedule", "Fee Schedule", columns, service.visibleFees(module));
    }

    @GetMapping("/new")
    public String create(Model model) {
        FeeForm form = new FeeForm();
        form.setEntityId(lookups.defaultEntity().getId());
        form.setCurrency(lookups.defaultEntity().getBaseCurrency());
        form.setModuleCode(properties.getModule().getCode());
        return form(form, null, model);
    }

    @GetMapping("/{id}")
    public String edit(@PathVariable("id") Long id, Model model) {
        FeeSchedule fee = service.get(id);
        return form(FeeForm.from(fee), fee, model);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("form") FeeForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            FeeSchedule saved = service.save(form);
            redirect.addFlashAttribute("success", "Fee " + saved.getModuleCode() + " / " + saved.getFeeCode() + " saved");
            return "redirect:/admin/fees";
        } catch (DataAccessException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    private String form(FeeForm form, FeeSchedule fee, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("fee", fee);
        model.addAttribute("entities", lookups.legalEntities());
        model.addAttribute("central", service.isCentralAdmin());
        model.addAttribute("modules", properties.getModules());
        return "common/fees/form";
    }
}
