package com.rollingstone.turfclub.ar.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.rollingstone.turfclub.ar.service.AgeingService;
import com.rollingstone.turfclub.ar.service.AgeingService.Row;
import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;

import jakarta.servlet.http.HttpServletResponse;

@Controller
public class AgeingController {

    private final AgeingService service;
    private final ExcelExporter excel;

    public AgeingController(AgeingService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping("/ageing")
    public String ageing(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
                         @RequestParam(name = "customerPartyId", required = false) Long customerPartyId, Model model) {
        model.addAttribute("ageing", service.ageing(asOf, customerPartyId));
        model.addAttribute("buckets", AgeingService.BUCKETS);
        model.addAttribute("customerPartyId", customerPartyId);
        model.addAttribute("glCheck", service.glCheck());
        return "ar/ageing";
    }

    @GetMapping("/ageing/export")
    public void export(@RequestParam(name = "asOf", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
                       @RequestParam(name = "customerPartyId", required = false) Long customerPartyId,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<Row>> columns = List.of(
                ExcelColumn.of("Customer", (Row r) -> r.invoice().getCustomer().getDisplayName(), 30),
                ExcelColumn.of("Invoice", (Row r) -> r.invoice().getInvoiceNumber(), 18),
                ExcelColumn.of("Source", (Row r) -> r.invoice().getSourceModule() + " " + (r.invoice().getSourceReference() == null ? "" : r.invoice().getSourceReference()), 24),
                ExcelColumn.of("Invoice Date", (Row r) -> r.invoice().getInvoiceDate(), 12),
                ExcelColumn.of("Due Date", (Row r) -> r.invoice().getDueDate(), 12),
                ExcelColumn.of("Gross", (Row r) -> r.invoice().getGrossAmount(), 13),
                ExcelColumn.of("Received", Row::received, 13),
                ExcelColumn.of("Balance", Row::balance, 13),
                ExcelColumn.of("Days Overdue", Row::daysOverdue, 12),
                ExcelColumn.of("Bucket", Row::bucket, 10));
        excel.export(response, "ar-ageing", "AR Ageing", columns, service.ageing(asOf, customerPartyId).rows());
    }
}
