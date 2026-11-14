package com.rollingstone.turfclub.membership.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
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

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.membership.domain.MembershipRenewal;
import com.rollingstone.turfclub.membership.domain.RenewalStatus;
import com.rollingstone.turfclub.membership.service.RenewalService;
import com.rollingstone.turfclub.membership.service.RenewalService.RenewalFilter;

import jakarta.servlet.http.HttpServletResponse;

/** Renewals: register with export, bulk "generate renewals due" / "invoice all due", per-renewal actions. */
@Controller
@RequestMapping("/renewals")
public class RenewalController {

    private final RenewalService service;
    private final ExcelExporter excel;

    public RenewalController(RenewalService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "periodStart") Pageable pageable, Model model) {
        RenewalFilter filter = new RenewalFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", RenewalStatus.values());
        return "membership/renewals/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "periodStart") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<MembershipRenewal>> columns = List.of(
                ExcelColumn.of("Reference", MembershipRenewal::getReference, 12),
                ExcelColumn.of("Member No", (MembershipRenewal r) -> r.getMember().getMemberNumber(), 18),
                ExcelColumn.of("Name", (MembershipRenewal r) -> r.getMember().getParty().getDisplayName(), 28),
                ExcelColumn.of("Plan", (MembershipRenewal r) -> r.getMember().getPlan().getCode(), 10),
                ExcelColumn.of("Period Start", MembershipRenewal::getPeriodStart, 12),
                ExcelColumn.of("Period End", MembershipRenewal::getPeriodEnd, 12),
                ExcelColumn.of("Fee", MembershipRenewal::getFeeAmount, 12),
                ExcelColumn.of("Status", MembershipRenewal::getStatus, 10),
                ExcelColumn.of("Updated By", MembershipRenewal::getUpdatedBy, 16),
                ExcelColumn.of("Updated At", MembershipRenewal::getUpdatedAt, 18));
        excel.export(response, "membership-renewals", "Membership Renewals", columns,
                service.export(new RenewalFilter(q, status, from, to), pageable.getSort()));
    }

    @PostMapping("/generate")
    public String generate(RedirectAttributes redirect) {
        try {
            int raised = service.generateDue();
            redirect.addFlashAttribute("success", raised == 0 ? "No membership is due for renewal."
                    : raised + " renewal(s) raised (DUE) for memberships ending within the lead time.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/renewals?status=DUE";
    }

    @PostMapping("/invoice-all")
    public String invoiceAll(RedirectAttributes redirect) {
        try {
            int invoiced = service.invoiceAllDue();
            redirect.addFlashAttribute("success", invoiced + " renewal(s) invoiced (MEMBERSHIP_FEE sent to the GL).");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/renewals?status=INVOICED";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "memberId", required = false) Long memberId, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "INVOICE" -> {
                    MembershipRenewal r = service.invoice(id, versionNo);
                    redirect.addFlashAttribute("success", r.getReference() + " invoiced: " + r.getFeeAmount()
                            + " (MEMBERSHIP_FEE); membership runs to " + r.getPeriodEnd() + ".");
                }
                case "WAIVE" -> {
                    MembershipRenewal r = service.waive(id, versionNo);
                    redirect.addFlashAttribute("success", r.getReference() + " waived; membership runs to " + r.getPeriodEnd() + ".");
                }
                case "PAID" -> {
                    MembershipRenewal r = service.markPaid(id, versionNo);
                    redirect.addFlashAttribute("success", r.getReference() + " paid (MEMBERSHIP_RECEIPT).");
                }
                case "DELETE" -> {
                    service.delete(id, versionNo);
                    redirect.addFlashAttribute("success", "Renewal deleted.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return memberId == null ? "redirect:/renewals" : "redirect:/members/" + memberId;
    }
}
