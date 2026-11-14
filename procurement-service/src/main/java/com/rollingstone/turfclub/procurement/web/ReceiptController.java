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
import com.rollingstone.turfclub.procurement.domain.GoodsReceipt;
import com.rollingstone.turfclub.procurement.domain.GoodsReceiptLine;
import com.rollingstone.turfclub.procurement.domain.ReceiptStatus;
import com.rollingstone.turfclub.procurement.form.ReceiptForm;
import com.rollingstone.turfclub.procurement.form.ReceiptLineForm;
import com.rollingstone.turfclub.procurement.service.CatalogRefService;
import com.rollingstone.turfclub.procurement.service.ReceiptService;
import com.rollingstone.turfclub.procurement.service.ReceiptService.Outcome;
import com.rollingstone.turfclub.procurement.service.ReceiptService.ReceiptFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Goods receipts: started from a purchase order, edited while DRAFT, posted into stock, reversed back to the supplier. */
@Controller
public class ReceiptController {

    private final ReceiptService service;
    private final CatalogRefService catalog;
    private final ExcelExporter excel;

    public ReceiptController(ReceiptService service, CatalogRefService catalog, ExcelExporter excel) {
        this.service = service;
        this.catalog = catalog;
        this.excel = excel;
    }

    @GetMapping("/receipts")
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        ReceiptFilter filter = new ReceiptFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", ReceiptStatus.values());
        return "procurement/receipts/list";
    }

    @GetMapping("/receipts/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<GoodsReceipt>> columns = List.of(
                ExcelColumn.of("Receipt", GoodsReceipt::getReceiptNumber, 18),
                ExcelColumn.of("Received (venue)", GoodsReceipt::getReceivedAt, 18),
                ExcelColumn.of("PO", (GoodsReceipt g) -> g.getPurchaseOrder().getPoNumber(), 18),
                ExcelColumn.of("Supplier", (GoodsReceipt g) -> g.getPurchaseOrder().getSupplier().getParty().getDisplayName(), 28),
                ExcelColumn.of("Received By", (GoodsReceipt g) -> g.getReceivedBy().getDisplayName(), 22),
                ExcelColumn.of("Value", (GoodsReceipt g) -> service.value(service.lines(g.getId())), 13),
                ExcelColumn.of("Status", GoodsReceipt::getStatus, 10),
                ExcelColumn.of("Updated By", GoodsReceipt::getUpdatedBy, 16));
        excel.export(response, "goods-receipts", "Goods Receipts", columns,
                service.export(new ReceiptFilter(q, status, from, to), pageable.getSort()));
    }

    @PostMapping("/orders/{poId}/receipts")
    public String create(@PathVariable("poId") Long poId, @Valid @ModelAttribute("receiptForm") ReceiptForm form, BindingResult binding,
                         RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select who received the goods and the stock location.");
            return "redirect:/orders/" + poId;
        }
        try {
            GoodsReceipt g = service.create(poId, form);
            redirect.addFlashAttribute("success", "Goods receipt " + g.getReceiptNumber() + " drafted for everything outstanding - "
                    + "adjust what arrived, then post it.");
            return "redirect:/receipts/" + g.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            return "redirect:/orders/" + poId;
        }
    }

    @GetMapping("/receipts/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        GoodsReceipt g = service.get(id);
        List<GoodsReceiptLine> lines = service.lines(id);
        model.addAttribute("receipt", g);
        model.addAttribute("lines", lines);
        model.addAttribute("total", service.value(lines));
        model.addAttribute("locations", catalog.locations());
        return "procurement/receipts/view";
    }

    @PostMapping("/receipts/{id}/lines")
    public String updateLine(@PathVariable("id") Long id, @Valid @ModelAttribute ReceiptLineForm form, BindingResult binding,
                             RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter a positive quantity received, the quantity accepted and the location.");
            return "redirect:/receipts/" + id;
        }
        try {
            service.updateLine(id, form);
            redirect.addFlashAttribute("success", "Line updated.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/receipts/" + id;
    }

    @PostMapping("/receipts/{id}/lines/{lineId}/delete")
    public String removeLine(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.removeLine(id, lineId);
            redirect.addFlashAttribute("success", "Line removed - it stays outstanding on the order.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/receipts/" + id;
    }

    @PostMapping("/receipts/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         RedirectAttributes redirect) {
        try {
            switch (action) {
                case "POST" -> {
                    Outcome o = service.post(id, versionNo);
                    redirect.addFlashAttribute("success", o.receipt().getReceiptNumber() + " posted: " + o.stockLines()
                            + " line(s) into stock, value " + o.value() + "; order is now " + o.orderStatus() + ".");
                }
                case "REVERSE" -> {
                    Outcome o = service.reverse(id, versionNo);
                    redirect.addFlashAttribute("success", o.receipt().getReceiptNumber() + " reversed: " + o.stockLines()
                            + " line(s) returned to the supplier, value " + o.value() + "; order is now " + o.orderStatus() + ".");
                }
                case "DISCARD" -> {
                    String number = service.discard(id, versionNo);
                    redirect.addFlashAttribute("success", "Draft " + number + " discarded.");
                    return "redirect:/receipts";
                }
                default -> throw new IllegalArgumentException("Unknown action " + action + ".");
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/receipts/" + id;
    }
}
