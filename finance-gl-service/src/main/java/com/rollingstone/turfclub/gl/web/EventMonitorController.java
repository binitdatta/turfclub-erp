package com.rollingstone.turfclub.gl.web;

import java.io.IOException;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.gl.domain.OutboxEventView;
import com.rollingstone.turfclub.gl.service.OutboxMonitorService;

import jakarta.servlet.http.HttpServletResponse;

/** Accounting events sent by every module (integration.accounting_event_outbox). */
@Controller
@RequestMapping("/events")
public class EventMonitorController {

    private final OutboxMonitorService service;
    private final ExcelExporter excel;

    public EventMonitorController(OutboxMonitorService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @org.springframework.web.bind.annotation.ModelAttribute("statuses")
    public List<String> statuses() {
        return List.of("PENDING", "POSTED", "FAILED");
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "module", required = false) String module,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        model.addAttribute("page", service.search(q, module, status, pageable));
        model.addAttribute("q", q);
        model.addAttribute("module", module);
        model.addAttribute("status", status);
        return "gl/events/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "module", required = false) String module,
                       @RequestParam(name = "status", required = false) String status,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<OutboxEventView>> columns = List.of(
                ExcelColumn.of("Id", OutboxEventView::getId, 8),
                ExcelColumn.of("Created (UTC)", OutboxEventView::getCreatedAt, 20),
                ExcelColumn.of("Module", OutboxEventView::getSourceModule, 14),
                ExcelColumn.of("Event Code", OutboxEventView::getEventCode, 24),
                ExcelColumn.of("Reference", OutboxEventView::getSourceReference, 28),
                ExcelColumn.of("Event Date", OutboxEventView::getEventDate, 12),
                ExcelColumn.of("Currency", OutboxEventView::getCurrency, 10),
                ExcelColumn.of("Amount", OutboxEventView::getAmount, 14),
                ExcelColumn.of("Status", OutboxEventView::getStatus, 10),
                ExcelColumn.of("Attempts", OutboxEventView::getAttempts, 10),
                ExcelColumn.of("Journal Id", OutboxEventView::getJournalId, 10),
                ExcelColumn.of("Last Error", OutboxEventView::getLastError, 60));
        excel.export(response, "accounting-events", "Accounting Events", columns, service.export(q, module, status, pageable.getSort()));
    }

    @PostMapping("/{id}/retry")
    public String retry(@PathVariable("id") Long id, RedirectAttributes redirect) {
        if (service.retry(id)) {
            redirect.addFlashAttribute("success", "Event " + id + " queued for another attempt");
        } else {
            redirect.addFlashAttribute("error", "Only FAILED events can be retried");
        }
        return "redirect:/events?status=PENDING";
    }
}
