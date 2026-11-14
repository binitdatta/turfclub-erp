package com.rollingstone.turfclub.ap.web;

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

import com.rollingstone.turfclub.ap.domain.ApPayment;
import com.rollingstone.turfclub.ap.domain.PaymentStatus;
import com.rollingstone.turfclub.ap.service.ApSettings;
import com.rollingstone.turfclub.ap.service.PaymentService;
import com.rollingstone.turfclub.ap.service.PaymentService.PaymentFilter;
import com.rollingstone.turfclub.ap.service.PaymentService.RunResult;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;

/** Payment register, execute / reverse, and the payment run (pay everything due by a date). */
@Controller
@RequestMapping("/payments")
public class PaymentController {

    private final PaymentService service;
    private final ApSettings settings;
    private final ExcelExporter excel;

    public PaymentController(PaymentService service, ApSettings settings, ExcelExporter excel) {
        this.service = service;
        this.settings = settings;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        PaymentFilter filter = new PaymentFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", PaymentStatus.values());
        model.addAttribute("banks", service.bankAccounts());
        model.addAttribute("today", settings.today());
        return "ap/payments/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<ApPayment>> columns = List.of(
                ExcelColumn.of("Payment", ApPayment::getPaymentReference, 18),
                ExcelColumn.of("Paid On", ApPayment::getPaidOn, 12),
                ExcelColumn.of("Invoice", (ApPayment p) -> p.getInvoice().getInvoiceNumber(), 16),
                ExcelColumn.of("Supplier", (ApPayment p) -> p.getInvoice().getSupplier().getParty().getDisplayName(), 30),
                ExcelColumn.of("Bank", (ApPayment p) -> p.getBankAccount() == null ? "" : p.getBankAccount().getLabel(), 30),
                ExcelColumn.of("Amount", ApPayment::getAmount, 13),
                ExcelColumn.of("Status", ApPayment::getStatus, 10),
                ExcelColumn.of("By", ApPayment::getUpdatedBy, 16));
        excel.export(response, "supplier-payments", "Supplier Payments", columns,
                service.export(new PaymentFilter(q, status, from, to), pageable.getSort()));
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         @RequestParam(name = "invoiceId", required = false) Long invoiceId, RedirectAttributes redirect) {
        try {
            ApPayment p = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Payment " + p.getPaymentReference() + " is now " + p.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return invoiceId == null ? "redirect:/payments" : "redirect:/invoices/" + invoiceId;
    }

    @PostMapping("/run")
    public String run(@RequestParam("dueBy") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueBy,
                      @RequestParam("bankAccountId") Long bankAccountId, RedirectAttributes redirect) {
        RunResult r = service.payDue(dueBy, bankAccountId);
        if (r.errors().isEmpty()) {
            redirect.addFlashAttribute("success", "Payment run: " + r.paid() + " invoice(s) due by " + dueBy + " paid, total " + r.total() + ".");
        } else {
            redirect.addFlashAttribute("warning", "Payment run: " + r.paid() + " paid (" + r.total() + "); not paid: " + String.join("; ", r.errors()));
        }
        return "redirect:/payments";
    }
}
