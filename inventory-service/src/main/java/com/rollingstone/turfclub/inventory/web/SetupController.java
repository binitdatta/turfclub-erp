package com.rollingstone.turfclub.inventory.web;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.lookup.InventoryGlClasses;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.inventory.form.CategoryForm;
import com.rollingstone.turfclub.inventory.form.LocationForm;
import com.rollingstone.turfclub.inventory.service.CatalogService;

import jakarta.validation.Valid;

/** Categories (with GL class) and stock locations, maintained inline. */
@Controller
@RequestMapping("/setup")
public class SetupController {

    private final CatalogService service;
    private final LookupService lookups;
    private final RefDataService refData;

    public SetupController(CatalogService service, LookupService lookups, RefDataService refData) {
        this.service = service;
        this.lookups = lookups;
        this.refData = refData;
    }

    @GetMapping("/categories")
    public String categories(Model model) {
        var categories = service.categories();
        java.util.Map<String, String> classes = new java.util.HashMap<>();
        categories.forEach(c -> classes.put(c.getCode(), service.glClassOf(c)));
        model.addAttribute("categories", categories);
        model.addAttribute("classes", classes);
        model.addAttribute("glClasses", refData.options(InventoryGlClasses.CLASS_DOMAIN));
        model.addAttribute("form", new CategoryForm());
        return "inventory/setup/categories";
    }

    @PostMapping("/categories")
    public String saveCategory(@Valid @ModelAttribute("form") CategoryForm form, BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter a code (letters, digits, _), a name and the GL class.");
            return "redirect:/setup/categories";
        }
        try {
            var c = service.saveCategory(form);
            redirect.addFlashAttribute("success", "Category " + c.getCode() + " saved (GL class " + form.getGlClass() + ").");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/setup/categories";
    }

    @GetMapping("/locations")
    public String locations(Model model) {
        model.addAttribute("locations", service.locations());
        model.addAttribute("venues", lookups.venues());
        LocationForm form = new LocationForm();
        if (!lookups.venues().isEmpty()) {
            form.setVenueId(lookups.venues().get(0).getId());
        }
        model.addAttribute("form", form);
        return "inventory/setup/locations";
    }

    @PostMapping("/locations")
    public String saveLocation(@Valid @ModelAttribute("form") LocationForm form, BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the venue and enter a code and a name.");
            return "redirect:/setup/locations";
        }
        try {
            var l = service.saveLocation(form);
            redirect.addFlashAttribute("success", "Location " + l.getCode() + " saved.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/setup/locations";
    }
}
