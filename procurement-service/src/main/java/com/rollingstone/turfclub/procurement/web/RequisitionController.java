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
import com.rollingstone.turfclub.procurement.domain.PurchaseOrder;
import com.rollingstone.turfclub.procurement.domain.PurchaseRequisition;
import com.rollingstone.turfclub.procurement.domain.RequisitionLine;
import com.rollingstone.turfclub.procurement.domain.RequisitionStatus;
import com.rollingstone.turfclub.procurement.form.OrderForm;
import com.rollingstone.turfclub.procurement.form.RequisitionForm;
import com.rollingstone.turfclub.procurement.form.RequisitionLineForm;
import com.rollingstone.turfclub.procurement.service.CatalogRefService;
import com.rollingstone.turfclub.procurement.service.PurchaseOrderService;
import com.rollingstone.turfclub.procurement.service.RequisitionService;
import com.rollingstone.turfclub.procurement.service.RequisitionService.RequisitionFilter;
import com.rollingstone.turfclub.procurement.service.SupplierService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/requisitions")
public class RequisitionController {

    private final RequisitionService service;
    private final PurchaseOrderService orderService;
    private final SupplierService supplierService;
    private final CatalogRefService catalog;
    private final ExcelExporter excel;

    public RequisitionController(RequisitionService service, PurchaseOrderService orderService, SupplierService supplierService,
                                 CatalogRefService catalog, ExcelExporter excel) {
        this.service = service;
        this.orderService = orderService;
        this.supplierService = supplierService;
        this.catalog = catalog;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        RequisitionFilter filter = new RequisitionFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", RequisitionStatus.values());
        return "procurement/requisitions/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<PurchaseRequisition>> columns = List.of(
                ExcelColumn.of("Requisition", PurchaseRequisition::getRequisitionNo, 18),
                ExcelColumn.of("Requested On", PurchaseRequisition::getRequestedOn, 13),
                ExcelColumn.of("Requester", (PurchaseRequisition r) -> r.getRequester().getDisplayName(), 26),
                ExcelColumn.of("Status", PurchaseRequisition::getStatus, 11),
                ExcelColumn.of("Created By", PurchaseRequisition::getCreatedBy, 16),
                ExcelColumn.of("Updated By", PurchaseRequisition::getUpdatedBy, 16));
        excel.export(response, "requisitions", "Purchase Requisitions", columns,
                service.export(new RequisitionFilter(q, status, from, to), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "fromReorder", required = false) boolean fromReorder, Model model) {
        RequisitionForm form = new RequisitionForm();
        form.setFromReorder(fromReorder);
        model.addAttribute("form", form);
        return "procurement/requisitions/form";
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") RequisitionForm form, BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return "procurement/requisitions/form";
        }
        try {
            PurchaseRequisition r = service.create(form);
            int lines = service.lines(r.getId()).size();
            redirect.addFlashAttribute("success", "Requisition " + r.getRequisitionNo() + " created"
                    + (lines > 0 ? " with " + lines + " line(s) from the reorder report." : " - add its lines."));
            return "redirect:/requisitions/" + r.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return "procurement/requisitions/form";
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        PurchaseRequisition r = service.get(id);
        List<RequisitionLine> lines = service.lines(id);
        model.addAttribute("requisition", r);
        model.addAttribute("lines", lines);
        model.addAttribute("total", service.estimatedTotal(lines));
        model.addAttribute("orders", orderService.ofRequisition(id));
        model.addAttribute("items", catalog.activeItems());
        model.addAttribute("suppliers", supplierService.active());
        model.addAttribute("lineForm", new RequisitionLineForm());
        model.addAttribute("orderForm", new OrderForm());
        return "procurement/requisitions/view";
    }

    @PostMapping("/{id}/lines")
    public String addLine(@PathVariable("id") Long id, @Valid @ModelAttribute("lineForm") RequisitionLineForm form,
                          BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the item and enter a positive quantity.");
            return "redirect:/requisitions/" + id;
        }
        try {
            RequisitionLine l = service.addLine(id, form);
            redirect.addFlashAttribute("success", "Line " + l.getLineNo() + " added.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/requisitions/" + id;
    }

    @PostMapping("/{id}/lines/{lineId}/delete")
    public String removeLine(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.removeLine(id, lineId);
            redirect.addFlashAttribute("success", "Line removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/requisitions/" + id;
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         RedirectAttributes redirect) {
        try {
            PurchaseRequisition r = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Requisition " + r.getRequisitionNo() + " is now " + r.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/requisitions/" + id;
    }

    @PostMapping("/{id}/order")
    public String order(@PathVariable("id") Long id, @RequestParam("versionNo") Long versionNo,
                        @Valid @ModelAttribute("orderForm") OrderForm form, BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the supplier to order from.");
            return "redirect:/requisitions/" + id;
        }
        try {
            PurchaseOrder po = service.order(id, versionNo, form);
            redirect.addFlashAttribute("success", "Purchase order " + po.getPoNumber() + " raised (DRAFT) - review the prices, then approve.");
            return "redirect:/orders/" + po.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/requisitions/" + id;
        }
    }
}
