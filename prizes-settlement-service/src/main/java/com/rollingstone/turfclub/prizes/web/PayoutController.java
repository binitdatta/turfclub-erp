package com.rollingstone.turfclub.prizes.web;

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

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.prizes.domain.PayoutStatus;
import com.rollingstone.turfclub.prizes.domain.TicketPayout;
import com.rollingstone.turfclub.prizes.service.PayoutService;
import com.rollingstone.turfclub.prizes.service.PayoutService.PayoutFilter;

import jakarta.servlet.http.HttpServletResponse;

/** Ticket payouts: grid with export, payout page (winner, approve, pay at the window, cancel). */
@Controller
@RequestMapping("/payouts")
public class PayoutController {

    private final PayoutService service;
    private final ExcelExporter excel;

    public PayoutController(PayoutService service, ExcelExporter excel) {
        this.service = service;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, Model model) {
        PayoutFilter filter = new PayoutFilter(q, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", PayoutStatus.values());
        return "prizes/payouts/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<TicketPayout>> columns = List.of(
                ExcelColumn.of("Ticket", (TicketPayout p) -> p.getTicket().getTicketNumber(), 18),
                ExcelColumn.of("Meeting", (TicketPayout p) -> p.getTicket().getPool().getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Race", (TicketPayout p) -> p.getTicket().getPool().getRace().getLabel(), 28),
                ExcelColumn.of("Bet Type", (TicketPayout p) -> p.getTicket().getPool().getBetType(), 10),
                ExcelColumn.of("Stake", (TicketPayout p) -> p.getTicket().getStakeAmount(), 11),
                ExcelColumn.of("Gross", TicketPayout::getGrossAmount, 13),
                ExcelColumn.of("Tax Withheld", TicketPayout::getTaxWithheld, 12),
                ExcelColumn.of("Paid", TicketPayout::getPaidAmount, 13),
                ExcelColumn.of("Winner", (TicketPayout p) -> p.getBeneficiary() == null ? "" : p.getBeneficiary().getLabel(), 28),
                ExcelColumn.of("Status", TicketPayout::getStatus, 11),
                ExcelColumn.of("Payment Ref", TicketPayout::getPaymentReference, 18),
                ExcelColumn.of("Paid At (UTC)", TicketPayout::getPaidAt, 18));
        excel.export(response, "ticket-payouts", "Ticket Payouts", columns,
                service.export(new PayoutFilter(q, status, from, to), pageable.getSort()));
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        model.addAttribute("payout", service.get(id));
        return "prizes/payouts/view";
    }

    @PostMapping("/{id}/beneficiary")
    public String beneficiary(@PathVariable("id") Long id, @RequestParam(name = "versionNo", required = false) Long versionNo,
                              @RequestParam(name = "beneficiaryPartyId", required = false) Long partyId, RedirectAttributes redirect) {
        try {
            service.setBeneficiary(id, versionNo, partyId);
            redirect.addFlashAttribute("success", "Winner recorded.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/payouts/" + id;
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "raceId", required = false) Long raceId, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "APPROVE" -> {
                    service.approve(id, versionNo);
                    redirect.addFlashAttribute("success", "Payout approved - it can be paid at the window.");
                }
                case "PAY" -> {
                    TicketPayout p = service.pay(id, versionNo);
                    redirect.addFlashAttribute("success", "Paid " + p.getPaidAmount() + " (" + p.getPaymentReference() + ")"
                            + (p.getTaxWithheld().signum() > 0 ? ", tax withheld " + p.getTaxWithheld() : "") + ".");
                }
                case "CANCEL" -> {
                    service.cancel(id, versionNo);
                    redirect.addFlashAttribute("success", "Payout cancelled.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return raceId == null ? "redirect:/payouts/" + id : "redirect:/races/" + raceId;
    }
}
