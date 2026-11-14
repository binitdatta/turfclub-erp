package com.rollingstone.turfclub.procurement.web;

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
import com.rollingstone.turfclub.procurement.domain.Supplier;
import com.rollingstone.turfclub.procurement.domain.SupplierStatus;
import com.rollingstone.turfclub.procurement.form.SupplierForm;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService.OrderFilter;
import com.rollingstone.turfclub.procurement.service.SupplierService;
import com.rollingstone.turfclub.procurement.service.SupplierService.SupplierFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/suppliers")
public class SupplierController {

    private final SupplierService service;
    private final PurchaseOrderService orderService;
    private final ExcelExporter excel;

    public SupplierController(SupplierService service, PurchaseOrderService orderService, ExcelExporter excel) {
        this.service = service;
        this.orderService = orderService;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(size = 25, sort = "supplierCode") Pageable pageable, Model model) {
        SupplierFilter filter = new SupplierFilter(q, status);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", SupplierStatus.values());
        return "procurement/suppliers/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(sort = "supplierCode") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Supplier>> columns = List.of(
                ExcelColumn.of("Code", Supplier::getSupplierCode, 14),
                ExcelColumn.of("Name", (Supplier s) -> s.getParty().getDisplayName(), 32),
                ExcelColumn.of("Party Ref", (Supplier s) -> s.getParty().getExternalRef(), 14),
                ExcelColumn.of("Terms (days)", Supplier::getPaymentTermsDays, 12),
                ExcelColumn.of("Tax Id", Supplier::getTaxIdentifier, 16),
                ExcelColumn.of("Status", Supplier::getStatus, 10),
                ExcelColumn.of("Updated By", Supplier::getUpdatedBy, 16));
        excel.export(response, "suppliers", "Suppliers", columns, service.export(new SupplierFilter(q, status), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        return form(new SupplierForm(), null, model);
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        Supplier s = service.get(id);
        model.addAttribute("supplier", s);
        model.addAttribute("orders", orderService.search(new OrderFilter(null, null, id, null, null),
                org.springframework.data.domain.PageRequest.of(0, 20, org.springframework.data.domain.Sort.by("id").descending())).getContent());
        return form(SupplierForm.from(s), s, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") SupplierForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        Supplier existing = form.getId() == null ? null : service.get(form.getId());
        if (binding.hasErrors()) {
            return form(form, existing, model);
        }
        try {
            Supplier s = service.save(form);
            redirect.addFlashAttribute("success", "Supplier " + s.getSupplierCode() + " saved"
                    + (s.is(SupplierStatus.PENDING) ? " - PENDING until activated." : "."));
            return "redirect:/suppliers/" + s.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, existing, model);
        }
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         RedirectAttributes redirect) {
        try {
            Supplier s = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Supplier " + s.getSupplierCode() + " is now " + s.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/suppliers/" + id;
    }

    private String form(SupplierForm form, Supplier supplier, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("supplier", supplier);
        if (!model.containsAttribute("orders")) {
            model.addAttribute("orders", List.of());
        }
        return "procurement/suppliers/form";
    }
}
