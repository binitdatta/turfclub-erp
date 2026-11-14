package com.rollingstone.turfclub.ar.web;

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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.ar.domain.ArReceipt;
import com.rollingstone.turfclub.ar.domain.ReceiptStatus;
import com.rollingstone.turfclub.ar.service.ReceiptService;
import com.rollingstone.turfclub.ar.service.ReceiptService.ReceiptFilter;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;

@Controller
@RequestMapping("/receipts")
public class ReceiptController {

    private final ReceiptService service;
    private final ExcelExporter excel;

    public ReceiptController(ReceiptService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        ReceiptFilter filter = new ReceiptFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", ReceiptStatus.values());
        return "ar/receipts/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<ArReceipt>> columns = List.of(
                ExcelColumn.of("Receipt", ArReceipt::getReceiptReference, 18),
                ExcelColumn.of("Received On", ArReceipt::getReceivedOn, 12),
                ExcelColumn.of("Invoice", (ArReceipt r) -> r.getInvoice().getInvoiceNumber(), 18),
                ExcelColumn.of("Customer", (ArReceipt r) -> r.getInvoice().getCustomer().getDisplayName(), 30),
                ExcelColumn.of("Bank", (ArReceipt r) -> r.getBankAccount() == null ? "(source module)" : r.getBankAccount().getLabel(), 30),
                ExcelColumn.of("Amount", ArReceipt::getAmount, 13),
                ExcelColumn.of("Status", ArReceipt::getStatus, 10),
                ExcelColumn.of("By", ArReceipt::getUpdatedBy, 16));
        excel.export(response, "customer-receipts", "Customer Receipts", columns,
                service.export(new ReceiptFilter(q, status, from, to), pageable.getSort()));
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         @RequestParam(name = "invoiceId", required = false) Long invoiceId, RedirectAttributes redirect) {
        try {
            ArReceipt r = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Receipt " + r.getReceiptReference() + " is now " + r.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return invoiceId == null ? "redirect:/receipts" : "redirect:/invoices/" + invoiceId;
    }
}
