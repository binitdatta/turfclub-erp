package com.rollingstone.turfclub.ap.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.rollingstone.turfclub.ap.service.AgeingService;
import com.rollingstone.turfclub.ap.service.AgeingService.Row;
import com.rollingstone.turfclub.ap.service.InvoiceService;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;

import jakarta.servlet.http.HttpServletResponse;

@Controller
public class AgeingController {

    private final AgeingService service;
    private final InvoiceService invoiceService;
    private final ExcelExporter excel;

    public AgeingController(AgeingService service, InvoiceService invoiceService, ExcelExporter excel) {
        this.service = service;
        this.invoiceService = invoiceService;
        this.excel = excel;
    }

    @GetMapping("/ageing")
    public String ageing(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
                         @RequestParam(name = "supplierId", required = false) Long supplierId, Model model) {
        model.addAttribute("ageing", service.ageing(asOf, supplierId));
        model.addAttribute("buckets", AgeingService.BUCKETS);
        model.addAttribute("supplierId", supplierId);
        model.addAttribute("suppliers", invoiceService.suppliers());
        model.addAttribute("glCheck", service.glCheck());
        return "ap/ageing";
    }

    @GetMapping("/ageing/export")
    public void export(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
                       @RequestParam(name = "supplierId", required = false) Long supplierId, HttpServletResponse response) throws IOException {
        List<ExcelColumn<Row>> columns = List.of(
                ExcelColumn.of("Supplier", (Row r) -> r.invoice().getSupplier().getLabel(), 30),
                ExcelColumn.of("Invoice", (Row r) -> r.invoice().getInvoiceNumber(), 16),
                ExcelColumn.of("Invoice Date", (Row r) -> r.invoice().getInvoiceDate(), 12),
                ExcelColumn.of("Due Date", (Row r) -> r.invoice().getDueDate(), 12),
                ExcelColumn.of("Gross", (Row r) -> r.invoice().getGrossAmount(), 13),
                ExcelColumn.of("Paid", Row::paid, 13),
                ExcelColumn.of("Balance", Row::balance, 13),
                ExcelColumn.of("Days Overdue", Row::daysOverdue, 12),
                ExcelColumn.of("Bucket", Row::bucket, 10));
        excel.export(response, "ap-ageing", "AP Ageing", columns, service.ageing(asOf, supplierId).rows());
    }
}
