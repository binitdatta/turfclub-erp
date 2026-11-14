package com.rollingstone.turfclub.core.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.identity.SecurityEvent;
import com.rollingstone.turfclub.core.domain.AuditAction;
import com.rollingstone.turfclub.core.domain.AuditEvent;
import com.rollingstone.turfclub.core.domain.BusinessExceptionRecord;
import com.rollingstone.turfclub.core.domain.ExceptionSeverity;
import com.rollingstone.turfclub.core.service.AuditFilter;
import com.rollingstone.turfclub.core.service.AuditService;

import jakarta.servlet.http.HttpServletResponse;

/** Audit & compliance views. The audit trail contains personal data: TC_AUDITOR / TC_ADMIN only. */
@Controller
@RequestMapping("/audit")
@PreAuthorize("@access.isAuditorOrAdmin()")
public class AuditController {

    private final AuditService service;
    private final ExcelExporter excel;

    public AuditController(AuditService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    // ------------------------------------------------------------------ audit trail
    @GetMapping("/events")
    public String events(@ModelAttribute("filter") AuditFilter filter,
                         @PageableDefault(size = 25, sort = "eventTime", direction = Sort.Direction.DESC) Pageable pageable,
                         Model model) {
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("schemas", service.schemas());
        model.addAttribute("tables", service.tables());
        model.addAttribute("actions", AuditAction.values());
        return "core/audit/events";
    }

    @GetMapping("/events/export")
    public void exportEvents(@ModelAttribute("filter") AuditFilter filter,
                             @PageableDefault(sort = "eventTime", direction = Sort.Direction.DESC) Pageable pageable,
                             HttpServletResponse response) throws IOException {
        List<ExcelColumn<AuditEvent>> columns = List.of(
                ExcelColumn.of("Event Time (UTC)", AuditEvent::getEventTime, 22),
                ExcelColumn.of("Schema", AuditEvent::getSchemaName, 18),
                ExcelColumn.of("Table", AuditEvent::getTableName, 22),
                ExcelColumn.of("Record Id", AuditEvent::getRecordId, 10),
                ExcelColumn.of("Action", AuditEvent::getAction, 10),
                ExcelColumn.of("Actor", AuditEvent::getActor, 20),
                ExcelColumn.of("Request Id", AuditEvent::getRequestId, 38),
                ExcelColumn.of("Before", AuditEvent::getBeforeJson, 60),
                ExcelColumn.of("After", AuditEvent::getAfterJson, 60));
        excel.export(response, "audit-trail", "Audit Trail", columns, service.export(filter, pageable.getSort()));
    }

    @GetMapping("/events/{id}")
    public String event(@PathVariable("id") Long id, Model model) {
        AuditEvent event = service.get(id);
        model.addAttribute("event", event);
        model.addAttribute("changes", service.diff(event));
        model.addAttribute("history", service.history(event));
        model.addAttribute("beforePretty", service.pretty(event.getBeforeJson()));
        model.addAttribute("afterPretty", service.pretty(event.getAfterJson()));
        return "core/audit/event";
    }

    // ------------------------------------------------------------------ security events
    @GetMapping("/security-events")
    public String securityEvents(@RequestParam(name = "q", required = false) String q,
                                 @RequestParam(name = "eventType", required = false) String eventType,
                                 @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                 @PageableDefault(size = 25, sort = "eventTime", direction = Sort.Direction.DESC) Pageable pageable,
                                 Model model) {
        model.addAttribute("page", service.securityEvents(q, eventType, from, to, pageable));
        model.addAttribute("q", q);
        model.addAttribute("eventType", eventType);
        model.addAttribute("from", from);
        model.addAttribute("to", to);
        return "core/audit/security-events";
    }

    @GetMapping("/security-events/export")
    public void exportSecurityEvents(@RequestParam(name = "q", required = false) String q,
                                     @RequestParam(name = "eventType", required = false) String eventType,
                                     @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                     @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                     @PageableDefault(sort = "eventTime", direction = Sort.Direction.DESC) Pageable pageable,
                                     HttpServletResponse response) throws IOException {
        List<ExcelColumn<SecurityEvent>> columns = List.of(
                ExcelColumn.of("Event Time (UTC)", SecurityEvent::getEventTime, 22),
                ExcelColumn.of("Event Type", SecurityEvent::getEventType, 18),
                ExcelColumn.of("Actor", SecurityEvent::getActor, 20),
                ExcelColumn.of("Outcome", SecurityEvent::getOutcome, 12),
                ExcelColumn.of("Resource", SecurityEvent::getResource, 30),
                ExcelColumn.of("Client IP", SecurityEvent::getClientIp, 16),
                ExcelColumn.of("Request Id", SecurityEvent::getRequestId, 38),
                ExcelColumn.of("Details", SecurityEvent::getDetails, 50));
        excel.export(response, "security-events", "Security Events", columns,
                service.exportSecurityEvents(q, eventType, from, to, pageable.getSort()));
    }

    // ------------------------------------------------------------------ business exceptions
    @GetMapping("/exceptions")
    public String exceptions(@RequestParam(name = "module", required = false) String module,
                             @RequestParam(name = "severity", required = false) String severity,
                             @RequestParam(name = "state", defaultValue = "OPEN") String state,
                             @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
                             Model model) {
        model.addAttribute("page", service.exceptions(module, severity, openFlag(state), pageable));
        model.addAttribute("module", module);
        model.addAttribute("severity", severity);
        model.addAttribute("state", state);
        model.addAttribute("severities", ExceptionSeverity.values());
        return "core/audit/exceptions";
    }

    @GetMapping("/exceptions/export")
    public void exportExceptions(@RequestParam(name = "module", required = false) String module,
                                 @RequestParam(name = "severity", required = false) String severity,
                                 @RequestParam(name = "state", defaultValue = "OPEN") String state,
                                 @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
                                 HttpServletResponse response) throws IOException {
        List<ExcelColumn<BusinessExceptionRecord>> columns = List.of(
                ExcelColumn.of("Raised At (UTC)", BusinessExceptionRecord::getCreatedAt, 22),
                ExcelColumn.of("Module", BusinessExceptionRecord::getSourceModule, 14),
                ExcelColumn.of("Reference", BusinessExceptionRecord::getEntityRef, 28),
                ExcelColumn.of("Code", BusinessExceptionRecord::getExceptionCode, 24),
                ExcelColumn.of("Severity", BusinessExceptionRecord::getSeverity, 12),
                ExcelColumn.of("Details", BusinessExceptionRecord::getDetails, 60),
                ExcelColumn.of("Resolved At", BusinessExceptionRecord::getResolvedAt, 22));
        excel.export(response, "business-exceptions", "Business Exceptions", columns,
                service.exportExceptions(module, severity, openFlag(state), pageable.getSort()));
    }

    /** OPEN -> unresolved only, RESOLVED -> resolved only, anything else -> all. */
    private static Boolean openFlag(String state) {
        if ("OPEN".equalsIgnoreCase(state)) {
            return Boolean.TRUE;
        }
        if ("RESOLVED".equalsIgnoreCase(state)) {
            return Boolean.FALSE;
        }
        return null;
    }

    @PostMapping("/exceptions/{id}/resolve")
    @PreAuthorize("@access.isAdmin()")
    public String resolve(@PathVariable("id") Long id, RedirectAttributes redirect) {
        service.resolveException(id);
        redirect.addFlashAttribute("success", "Exception marked as resolved");
        return "redirect:/audit/exceptions";
    }
}
