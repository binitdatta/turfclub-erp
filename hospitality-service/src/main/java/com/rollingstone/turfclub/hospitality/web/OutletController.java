package com.rollingstone.turfclub.hospitality.web;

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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.hospitality.domain.MenuItem;
import com.rollingstone.turfclub.hospitality.domain.Outlet;
import com.rollingstone.turfclub.hospitality.domain.OutletType;
import com.rollingstone.turfclub.hospitality.form.MenuItemForm;
import com.rollingstone.turfclub.hospitality.form.OutletForm;
import com.rollingstone.turfclub.hospitality.form.TableForm;
import com.rollingstone.turfclub.hospitality.service.OutletService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Outlets: list, new / edit, outlet page with tables and menu maintained inline; menu export. */
@Controller
@RequestMapping("/outlets")
public class OutletController {

    private final OutletService service;
    private final LookupService lookups;
    private final RefDataService refData;
    private final ExcelExporter excel;

    public OutletController(OutletService service, LookupService lookups, RefDataService refData, ExcelExporter excel) {
        this.service = service;
        this.lookups = lookups;
        this.refData = refData;
        this.excel = excel;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("outlets", service.all());
        return "hospitality/outlets/list";
    }

    @GetMapping("/new")
    public String create(Model model) {
        OutletForm form = new OutletForm();
        if (!lookups.venues().isEmpty()) {
            form.setVenueId(lookups.venues().get(0).getId());
        }
        return form(form, null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        Outlet outlet = service.get(id);
        return form(OutletForm.from(outlet), outlet, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") OutletForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            Outlet outlet = service.save(form);
            redirect.addFlashAttribute("success", "Outlet " + outlet.getCode() + " saved.");
            return "redirect:/outlets/" + outlet.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        model.addAttribute("outlet", service.get(id));
        model.addAttribute("tables", service.tables(id));
        model.addAttribute("menu", service.menu(id));
        model.addAttribute("tableForm", new TableForm());
        model.addAttribute("itemForm", new MenuItemForm());
        model.addAttribute("taxCodes", refData.options(OutletService.TAX_DOMAIN));
        return "hospitality/outlets/view";
    }

    @PostMapping("/{id}/tables")
    public String saveTable(@PathVariable("id") Long id, @Valid @ModelAttribute("tableForm") TableForm form, BindingResult binding,
                            RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter a table code and 1-500 seats.");
            return "redirect:/outlets/" + id;
        }
        try {
            var t = service.saveTable(id, form);
            redirect.addFlashAttribute("success", "Table " + t.getLabel() + " saved" + (Boolean.TRUE.equals(t.getActive()) ? "." : " (out of service)."));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/outlets/" + id;
    }

    @PostMapping("/{id}/menu")
    public String saveItem(@PathVariable("id") Long id, @Valid @ModelAttribute("itemForm") MenuItemForm form, BindingResult binding,
                           RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter SKU, name and a price (0 or more, whole cents).");
            return "redirect:/outlets/" + id;
        }
        try {
            var item = service.saveItem(id, form);
            redirect.addFlashAttribute("success", item.getLabel() + " saved at " + item.getPrice() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/outlets/" + id;
    }

    @GetMapping("/{id}/menu/export")
    public void exportMenu(@PathVariable("id") Long id, HttpServletResponse response) throws IOException {
        Outlet outlet = service.get(id);
        List<ExcelColumn<MenuItem>> columns = List.of(
                ExcelColumn.of("SKU", MenuItem::getSku, 14),
                ExcelColumn.of("Name", MenuItem::getName, 32),
                ExcelColumn.of("Price", MenuItem::getPrice, 11),
                ExcelColumn.of("Tax Code", MenuItem::getTaxCode, 10),
                ExcelColumn.of("Active", MenuItem::getActive, 8),
                ExcelColumn.of("Updated By", MenuItem::getUpdatedBy, 16));
        excel.export(response, "menu-" + outlet.getCode().toLowerCase(), "Menu " + outlet.getName(), columns, service.menu(id));
    }

    private String form(OutletForm form, Outlet outlet, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("outlet", outlet);
        model.addAttribute("venues", lookups.venues());
        model.addAttribute("types", OutletType.values());
        return "hospitality/outlets/form";
    }
}
