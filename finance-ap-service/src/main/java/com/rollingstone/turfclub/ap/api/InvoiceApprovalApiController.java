package com.rollingstone.turfclub.ap.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.ap.domain.ApInvoice;
import com.rollingstone.turfclub.ap.domain.ApInvoiceLine;
import com.rollingstone.turfclub.ap.service.InvoiceService;
import com.rollingstone.turfclub.ap.service.InvoiceService.MatchRow;
import com.rollingstone.turfclub.common.security.ActorContext;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Invoice approval for accounts payable (used by Ava, the AI Accounts Payable Clerk).
 * <ul>
 *   <li>GET /api/v1/invoices/{id}/match - the three-way match of a supplier invoice exactly as the ERP checks it on
 *       APPROVE: lines total against the gross, every PO line against what was received and not invoiced elsewhere
 *       (with the tolerance), plus the problems that would block approval. SVC_READ or AP_VIEW.</li>
 *   <li>POST /api/v1/invoices/{id}/status - APPROVE / REOPEN / VOID through the same service method as the screen, so
 *       every rule (match, tolerance, separate approver) applies. Needs SVC_AP_INVOICE_STATUS (the AI's service account,
 *       only after the policy or an AP manager allowed it in the workforce inbox) or AP_MANAGE.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class InvoiceApprovalApiController {

    private static final Logger log = LoggerFactory.getLogger(InvoiceApprovalApiController.class);

    public record MatchRowDto(Long poLineId, String label, String description, BigDecimal receivedValue, BigDecimal invoicedElsewhere,
                              BigDecimal open, BigDecimal thisInvoice, BigDecimal limit, BigDecimal variance, boolean ok) {
        static MatchRowDto of(MatchRow r) {
            return new MatchRowDto(r.poLineId(), r.label(), r.description(), r.receivedValue(), r.invoicedElsewhere(), r.open(),
                    r.thisInvoice(), r.limit(), r.getVariance(), r.ok());
        }
    }

    public record InvoiceMatchDto(Long invoiceId, String reference, String invoiceNumber, Long supplierId, String supplierCode,
                                  String supplierName, Long supplierPartyId, String supplierEmail, String poNumber,
                                  LocalDate invoiceDate, LocalDate dueDate, String currency, BigDecimal grossAmount,
                                  BigDecimal linesTotal, int lineCount, int linesWithoutPo, String status, Long versionNo,
                                  String createdBy, boolean ok, List<String> problems, List<MatchRowDto> rows) {
    }

    /** Body of POST /api/v1/invoices/{id}/status. */
    public record InvoiceStatusRequest(@NotBlank(message = "action is required")
                                       @Pattern(regexp = "APPROVE|REOPEN|VOID", message = "action must be APPROVE, REOPEN or VOID")
                                       String action,
                                       @NotBlank(message = "reason is required") @Size(max = 500) String reason,
                                       Long versionNo) {
    }

    private final InvoiceService invoices;

    public InvoiceApprovalApiController(InvoiceService invoices) {
        this.invoices = invoices;
    }

    @GetMapping("/invoices/{id}/match")
    @Transactional(readOnly = true)
    public InvoiceMatchDto match(@PathVariable("id") Long id) {
        ApInvoice inv = invoices.get(id);
        List<ApInvoiceLine> lines = invoices.lines(id);
        List<MatchRow> rows = invoices.match(inv, lines);
        BigDecimal total = invoices.linesTotal(lines);
        List<String> problems = new ArrayList<>();
        if (lines.isEmpty()) {
            problems.add("The invoice has no lines.");
        } else if (total.compareTo(inv.getGrossAmount()) != 0) {
            problems.add("The lines add up to " + total + " but the invoice gross is " + inv.getGrossAmount() + ".");
        }
        for (MatchRow r : rows) {
            if (!r.ok()) {
                problems.add("Line " + r.label() + " is invoiced at " + r.thisInvoice() + " but only " + r.open()
                        + " has been received and not invoiced (limit with tolerance " + r.limit() + ").");
            }
        }
        int withoutPo = (int) lines.stream().filter(l -> !l.isMatched()).count();
        return new InvoiceMatchDto(inv.getId(), inv.getReference(), inv.getInvoiceNumber(), inv.getSupplier().getId(),
                inv.getSupplier().getSupplierCode(), inv.getSupplier().getParty().getDisplayName(), inv.getSupplier().getParty().getId(),
                inv.getSupplier().getParty().getEmail(), inv.getPurchaseOrder() == null ? null : inv.getPurchaseOrder().getPoNumber(),
                inv.getInvoiceDate(), inv.getDueDate(), inv.getCurrency(), inv.getGrossAmount(), total, lines.size(), withoutPo,
                inv.getStatus(), inv.getVersionNo(), inv.getCreatedBy(), problems.isEmpty(), problems,
                rows.stream().map(MatchRowDto::of).toList());
    }

    @PostMapping("/invoices/{id}/status")
    @PreAuthorize("hasAnyRole('SVC_AP_INVOICE_STATUS', 'AP_MANAGE')")
    @Transactional
    public InvoiceMatchDto changeStatus(@PathVariable("id") Long id, @Valid @RequestBody InvoiceStatusRequest request) {
        log.info("Supplier invoice {} {} by {}: {}", id, request.action(), ActorContext.currentActor(), request.reason());
        invoices.changeStatus(id, request.action(), request.versionNo());
        return match(id);
    }
}
