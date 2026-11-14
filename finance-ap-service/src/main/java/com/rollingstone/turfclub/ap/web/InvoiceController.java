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
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.domain.ApInvoiceLine;
import com.rollingstone.turfclub.ap.domain.ApInvoiceStatus;
import com.rollingstone.turfclub.ap.domain.ApPayment;
import com.rollingstone.turfclub.ap.form.InvoiceForm;
import com.rollingstone.turfclub.ap.form.LineForm;
import com.rollingstone.turfclub.ap.form.PaymentForm;
import com.rollingstone.turfclub.ap.service.ApSettings;
import com.rollingstone.turfclub.ap.service.InvoiceService;
import com.rollingstone.turfclub.ap.service.InvoiceService.InvoiceFilter;
import com.rollingstone.turfclub.ap.service.PaymentService;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;
import com.rollingstone.turfclub.common.persistence.DbErrors;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Supplier invoices: register with export, entry (optionally from a PO), lines, match, approve, post, pay. */
@Controller
@RequestMapping("/invoices")
public class InvoiceController {

    private final InvoiceService service;
    private final PaymentService paymentService;
    private final GlBalanceReader gl;
    private final ApSettings settings;
    private final ExcelExporter excel;

    public InvoiceController(InvoiceService service, PaymentService paymentService, GlBalanceReader gl, ApSettings settings,
                             ExcelExporter excel) {
        this.service = service;
        this.paymentService = paymentService;
        this.gl = gl;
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
        InvoiceFilter filter = new InvoiceFilter(q, status, supplierId, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", ApInvoiceStatus.values());
        model.addAttribute("suppliers", service.suppliers());
        return "ap/invoices/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "supplierId", required = false) Long supplierId,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<ApInvoice>> columns = List.of(
                ExcelColumn.of("Ref", ApInvoice::getReference, 9),
                ExcelColumn.of("Invoice No", ApInvoice::getInvoiceNumber, 16),
                ExcelColumn.of("Supplier", (ApInvoice i) -> i.getSupplier().getSupplierCode(), 12),
                ExcelColumn.of("Supplier Name", (ApInvoice i) -> i.getSupplier().getParty().getDisplayName(), 30),
                ExcelColumn.of("PO", (ApInvoice i) -> i.getPurchaseOrder() == null ? "" : i.getPurchaseOrder().getPoNumber(), 16),
                ExcelColumn.of("Invoice Date", ApInvoice::getInvoiceDate, 12),
                ExcelColumn.of("Due Date", ApInvoice::getDueDate, 12),
                ExcelColumn.of("Currency", ApInvoice::getCurrency, 8),
                ExcelColumn.of("Gross", ApInvoice::getGrossAmount, 13),
                ExcelColumn.of("Status", ApInvoice::getStatus, 11),
                ExcelColumn.of("Entered By", ApInvoice::getCreatedBy, 16),
                ExcelColumn.of("Updated By", ApInvoice::getUpdatedBy, 16));
        excel.export(response, "supplier-invoices", "Supplier Invoices", columns,
                service.export(new InvoiceFilter(q, status, supplierId, from, to), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(@RequestParam(name = "poId", required = false) Long poId, Model model) {
        InvoiceForm form = new InvoiceForm();
        form.setInvoiceDate(settings.today());
        if (poId != null) {
            form.setPoId(poId);
            service.invoiceableOrders().stream().filter(o -> o.getId().equals(poId)).findFirst()
                    .ifPresent(o -> form.setSupplierId(o.getSupplier().getId()));
        }
        return form(form, null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        ApInvoice inv = service.get(id);
        return form(InvoiceForm.from(inv), inv, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") InvoiceForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        ApInvoice existing = form.getId() == null ? null : service.get(form.getId());
        if (binding.hasErrors()) {
            return form(form, existing, model);
        }
        try {
            ApInvoice inv = form.getId() == null ? service.create(form) : service.updateHeader(form);
            redirect.addFlashAttribute("success", "Invoice " + inv.getInvoiceNumber() + " saved (" + inv.getReference() + ", DRAFT).");
            return "redirect:/invoices/" + inv.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, existing, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        ApInvoice inv = service.get(id);
        List<ApInvoiceLine> lines = service.lines(id);
        List<ApPayment> payments = paymentService.ofInvoice(id);
        model.addAttribute("invoice", inv);
        model.addAttribute("lines", lines);
        model.addAttribute("linesTotal", service.linesTotal(lines));
        model.addAttribute("match", service.match(inv, lines));
        model.addAttribute("payments", payments);
        model.addAttribute("balance", paymentService.balance(inv));
        model.addAttribute("payable", paymentService.payable(inv));
        model.addAttribute("events", gl.events("AP", inv.getReference()));
        model.addAttribute("accounts", service.expenseAccounts(inv.getEntityId()));
        model.addAttribute("poLines", inv.getPurchaseOrder() == null ? List.of() : service.orderLines(inv.getPurchaseOrder().getId()));
        model.addAttribute("banks", paymentService.bankAccounts());
        model.addAttribute("lineForm", new LineForm());
        PaymentForm pf = new PaymentForm();
        pf.setPaidOn(settings.today());
        model.addAttribute("paymentForm", pf);
        model.addAttribute("separateApprover", settings.isSeparateApprover());
        model.addAttribute("tolerance", settings.tolerancePct(inv.getEntityId()));
        return "ap/invoices/view";
    }

    @PostMapping("/{id}/lines")
    public String addLine(@PathVariable("id") Long id, @Valid @ModelAttribute("lineForm") LineForm form, BindingResult binding,
                          RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter the description, the amount and the tax (0 when none).");
            return "redirect:/invoices/" + id;
        }
        try {
            ApInvoiceLine l = service.addLine(id, form);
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
            ApInvoice inv = "POST".equals(action) ? service.post(id, versionNo) : service.changeStatus(id, action, versionNo);
            redirect.addFlashAttribute("success", "Invoice " + inv.getInvoiceNumber() + " is now " + inv.getStatus()
                    + ("POST".equals(action) ? " - accounting events sent to the GL." : "."));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    @PostMapping("/{id}/payments")
    public String pay(@PathVariable("id") Long id, @Valid @ModelAttribute("paymentForm") PaymentForm form, BindingResult binding,
                      RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Select the bank account; the amount must be positive.");
            return "redirect:/invoices/" + id;
        }
        try {
            ApPayment p = paymentService.pay(id, form);
            redirect.addFlashAttribute("success", "Payment " + p.getPaymentReference() + " of " + p.getAmount() + " "
                    + (p.getStatus().equals("EXECUTED") ? "executed." : "scheduled (PENDING)."));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/invoices/" + id;
    }

    private String form(InvoiceForm form, ApInvoice invoice, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("invoice", invoice);
        model.addAttribute("suppliers", service.activeSuppliers());
        model.addAttribute("orders", service.invoiceableOrders());
        return "ap/invoices/form";
    }
}
