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
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.ar.domain.ArInvoice;
import com.rollingstone.turfclub.ar.domain.ArInvoiceLine;
import com.rollingstone.turfclub.ar.domain.ArInvoiceStatus;
import com.rollingstone.turfclub.ar.domain.ArReceipt;
import com.rollingstone.turfclub.ar.form.InvoiceForm;
import com.rollingstone.turfclub.ar.form.LineForm;
import com.rollingstone.turfclub.ar.form.ReceiptForm;
import com.rollingstone.turfclub.ar.service.ArSettings;
import com.rollingstone.turfclub.ar.service.InvoiceService;
import com.rollingstone.turfclub.ar.service.InvoiceService.InvoiceFilter;
import com.rollingstone.turfclub.ar.service.ReceiptService;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Customer invoices: register (raised here or taken over from modules), entry, lines, post, receipts. */
@Controller
@RequestMapping("/invoices")
public class InvoiceController {

    private final InvoiceService service;
    private final ReceiptService receiptService;
    private final GlBalanceReader gl;
    private final ArSettings settings;
    private final ExcelExporter excel;

    public InvoiceController(InvoiceService service, ReceiptService receiptService, GlBalanceReader gl, ArSettings settings,
                             ExcelExporter excel) {
        this.service = service;
        this.receiptService = receiptService;
        this.gl = gl;
        this.settings = settings;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "sourceModule", required = false) String sourceModule,
                       @RequestParam(name = "customerPartyId", required = false) Long customerPartyId,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        InvoiceFilter filter = new InvoiceFilter(q, status, sourceModule, customerPartyId, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", ArInvoiceStatus.values());
        model.addAttribute("modules", List.of("AR", "MEMBERSHIP", "HOSPITALITY", "HORSE", "PARTICIPANT", "RACING"));
        return "ar/invoices/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "sourceModule", required = false) String sourceModule,
                       @RequestParam(name = "customerPartyId", required = false) Long customerPartyId,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<ArInvoice>> columns = List.of(
                ExcelColumn.of("Invoice", ArInvoice::getInvoiceNumber, 18),
                ExcelColumn.of("Customer", (ArInvoice i) -> i.getCustomer().getDisplayName(), 30),
                ExcelColumn.of("Source", ArInvoice::getSourceModule, 12),
                ExcelColumn.of("Source Ref", ArInvoice::getSourceReference, 22),
                ExcelColumn.of("Invoice Date", ArInvoice::getInvoiceDate, 12),
                ExcelColumn.of("Due Date", ArInvoice::getDueDate, 12),
                ExcelColumn.of("Receivable", (ArInvoice i) -> i.getReceivableAccount() == null ? "" : i.getReceivableAccount().getAccountCode(), 10),
                ExcelColumn.of("Currency", ArInvoice::getCurrency, 8),
                ExcelColumn.of("Gross", ArInvoice::getGrossAmount, 13),
                ExcelColumn.of("Status", ArInvoice::getStatus, 10),
                ExcelColumn.of("Updated By", ArInvoice::getUpdatedBy, 16));
        excel.export(response, "customer-invoices", "Customer Invoices", columns,
                service.export(new InvoiceFilter(q, status, sourceModule, customerPartyId, from, to), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "customerPartyId", required = false) Long customerPartyId, Model model) {
        InvoiceForm form = new InvoiceForm();
        form.setCustomerPartyId(customerPartyId);
        form.setInvoiceDate(settings.today());
        return form(form, null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        ArInvoice inv = service.get(id);
        return form(InvoiceForm.from(inv), inv, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") InvoiceForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        ArInvoice existing = form.getId() == null ? null : service.get(form.getId());
        if (binding.hasErrors()) {
            return form(form, existing, model);
        }
        try {
            ArInvoice inv = form.getId() == null ? service.create(form) : service.updateHeader(form);
            redirect.addFlashAttribute("success", "Invoice " + inv.getInvoiceNumber() + " saved (DRAFT) - add its lines.");
            return "redirect:/invoices/" + inv.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, existing, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        ArInvoice inv = service.get(id);
        List<ArInvoiceLine> lines = service.lines(id);
        List<ArReceipt> receipts = receiptService.ofInvoice(id);
        model.addAttribute("invoice", inv);
        model.addAttribute("lines", lines);
        model.addAttribute("receipts", receipts);
        model.addAttribute("balance", receiptService.balance(inv));
        model.addAttribute("receivable", receiptService.receivable(inv));
        model.addAttribute("events", inv.isFromModule() ? gl.events(inv.getSourceModule(), inv.getSourceReference())
                : gl.events("AR", inv.getInvoiceNumber()));
        model.addAttribute("receiptEvents", receipts.stream().filter(r -> !r.isFromModule())
                .flatMap(r -> gl.events("AR", r.getReceiptReference()).stream()).toList());
        model.addAttribute("accounts", service.revenueAccounts(inv.getEntityId()));
        model.addAttribute("banks", receiptService.bankAccounts());
        model.addAttribute("lineForm", new LineForm());
        ReceiptForm rf = new ReceiptForm();
        rf.setReceivedOn(settings.today());
        model.addAttribute("receiptForm", rf);
        return "ar/invoices/view";
    }

    @PostMapping("/{id}/lines")
    public String addLine(@PathVariable("id") Long id, @Valid @ModelAttribute("lineForm") LineForm form, BindingResult binding,
                          RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the revenue account, enter the description, amount and tax (0 when none).");
            return "redirect:/invoices/" + id;
        }
        try {
            ArInvoiceLine l = service.addLine(id, form);
            redirect.addFlashAttribute("success", "Line " + l.getLineNo() + " added.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    @PostMapping("/{id}/lines/{lineId}/delete")
    public String removeLine(@PathVariable("id") Long id, @PathVariable("lineId") Long lineId, RedirectAttributes redirect) {
        try {
            service.removeLine(id, lineId);
            redirect.addFlashAttribute("success", "Line removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action, @RequestParam("versionNo") Long versionNo,
                         RedirectAttributes redirect) {
        try {
            ArInvoice inv = service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Invoice " + inv.getInvoiceNumber() + " is now " + inv.getStatus()
                    + ("POST".equals(action) ? " - accounting events sent to the GL." : "."));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    @PostMapping("/{id}/receipts")
    public String receive(@PathVariable("id") Long id, @Valid @ModelAttribute("receiptForm") ReceiptForm form, BindingResult binding,
                          RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the bank account; the amount must be positive.");
            return "redirect:/invoices/" + id;
        }
        try {
            ArReceipt r = receiptService.record(id, form);
            redirect.addFlashAttribute("success", "Receipt " + r.getReceiptReference() + " of " + r.getAmount() + " "
                    + ("CLEARED".equals(r.getStatus()) ? "recorded and cleared." : "recorded as PENDING (cheque)."));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    private String form(InvoiceForm form, ArInvoice invoice, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("invoice", invoice);
        return "ar/invoices/form";
    }
}
