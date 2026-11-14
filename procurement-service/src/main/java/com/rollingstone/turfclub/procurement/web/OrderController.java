package com.rollingstone.turfclub.procurement.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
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
import com.rollingstone.turfclub.procurement.domain.PoStatus;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseOrderLine;
import com.rollingstone.turfclub.procurement.form.OrderForm;
import com.rollingstone.turfclub.procurement.form.OrderLineForm;
import com.rollingstone.turfclub.procurement.form.ReceiptForm;
import com.rollingstone.turfclub.procurement.service.CatalogRefService;
import com.rollingstone.turfclub.procurement.service.ProcurementSettings;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService.OrderFilter;
import com.rollingstone.turfclub.procurement.service.SupplierService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/orders")
public class OrderController {

    private final PurchaseOrderService service;
    private final SupplierService supplierService;
    private final CatalogRefService catalog;
    private final ProcurementSettings settings;
    private final ExcelExporter excel;

    public OrderController(PurchaseOrderService service, SupplierService supplierService, CatalogRefService catalog,
                           ProcurementSettings settings, ExcelExporter excel) {
        this.service = service;
        this.supplierService = supplierService;
        this.catalog = catalog;
        this.settings = settings;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "supplierId", required = false) Long supplierId,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        OrderFilter filter = new OrderFilter(q, status, supplierId, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", PoStatus.values());
        model.addAttribute("suppliers", supplierService.active());
        return "procurement/orders/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "supplierId", required = false) Long supplierId,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<PurchaseOrder>> columns = List.of(
                ExcelColumn.of("PO", PurchaseOrder::getPoNumber, 18),
                ExcelColumn.of("Ordered On", PurchaseOrder::getOrderedOn, 12),
                ExcelColumn.of("Supplier", (PurchaseOrder o) -> o.getSupplier().getSupplierCode(), 12),
                ExcelColumn.of("Supplier Name", (PurchaseOrder o) -> o.getSupplier().getParty().getDisplayName(), 30),
                ExcelColumn.of("Currency", PurchaseOrder::getCurrency, 9),
                ExcelColumn.of("Total", (PurchaseOrder o) -> service.total(o.getId()), 13),
                ExcelColumn.of("Status", PurchaseOrder::getStatus, 14),
                ExcelColumn.of("Created By", PurchaseOrder::getCreatedBy, 16),
                ExcelColumn.of("Updated By", PurchaseOrder::getUpdatedBy, 16));
        excel.export(response, "purchase-orders", "Purchase Orders", columns,
                service.export(new OrderFilter(q, status, supplierId, from, to), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "supplierId", required = false) Long supplierId, Model model) {
        OrderForm form = new OrderForm();
        form.setSupplierId(supplierId);
        return form(form, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") OrderForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, model);
        }
        try {
            PurchaseOrder po = service.create(form);
            redirect.addFlashAttribute("success", "Purchase order " + po.getPoNumber() + " created (DRAFT) - add its lines.");
            return "redirect:/orders/" + po.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        PurchaseOrder po = service.get(id);
        List<PurchaseOrderLine> lines = service.lines(id);
        model.addAttribute("po", po);
        model.addAttribute("lines", lines);
        model.addAttribute("total", service.total(id));
        model.addAttribute("receipts", service.receipts(id));
        model.addAttribute("items", catalog.activeItems());
        model.addAttribute("locations", catalog.locations());
        model.addAttribute("lineForm", new OrderLineForm());
        model.addAttribute("receiptForm", new ReceiptForm());
        model.addAttribute("separateApprover", settings.isSeparateApprover());
        return "procurement/orders/view";
    }

    @PostMapping("/{id}/lines")
    public String addLine(@PathVariable("id") Long id, @Valid @ModelAttribute("lineForm") OrderLineForm form, BindingResult binding,
                          RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the item and enter a positive quantity.");
            return "redirect:/orders/" + id;
        }
        try {
            PurchaseOrderLine l = service.addLine(id, form);
            redirect.addFlashAttribute("success", "Line " + l.getLineNo() + " added.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/lines/{lineId}/delete")
    public String removeLine(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.removeLine(id, lineId);
            redirect.addFlashAttribute("success", "Line removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         RedirectAttributes redirect) {
        try {
            PurchaseOrder po = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Purchase order " + po.getPoNumber() + " is now " + po.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/orders/" + id;
    }

    private String form(OrderForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("suppliers", supplierService.active());
        return "procurement/orders/form";
    }
}
