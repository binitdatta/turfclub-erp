package com.rollingstone.turfclub.wagering.web;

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
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.BettingPool;
import com.rollingstone.turfclub.wagering.domain.PoolSettlement;
import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.service.PoolService;
import com.rollingstone.turfclub.wagering.service.PoolService.PoolFilter;
import com.rollingstone.turfclub.wagering.service.SettlementService;
import com.rollingstone.turfclub.wagering.service.SettlementService.PoolResult;
import com.rollingstone.turfclub.wagering.service.TicketService;

import jakarta.servlet.http.HttpServletResponse;

/** Betting pools: grid with export, pool page (tickets, settlement, dividends) and status actions. */
@Controller
@RequestMapping("/pools")
public class PoolController {

    private final PoolService service;
    private final TicketService ticketService;
    private final SettlementService settlementService;
    private final ExcelExporter excel;

    public PoolController(PoolService service, TicketService ticketService, SettlementService settlementService,
                          ExcelExporter excel) {
        this.service = service;
        this.ticketService = ticketService;
        this.settlementService = settlementService;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "race.scheduledStart", direction = Sort.Direction.DESC) Pageable pageable,
                       Model model) {
        PoolFilter filter = new PoolFilter(q, betType, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("betTypes", BetType.values());
        model.addAttribute("statuses", PoolStatus.values());
        return "wagering/pools/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "race.scheduledStart", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<ExcelColumn<BettingPool>> columns = List.of(
                ExcelColumn.of("Meeting", (BettingPool p) -> p.getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Date", (BettingPool p) -> p.getRace().getMeeting().getMeetingDate(), 12),
                ExcelColumn.of("Race", (BettingPool p) -> p.getRace().getLabel(), 28),
                ExcelColumn.of("Start (venue)", (BettingPool p) -> p.getRace().getScheduledStart(), 18),
                ExcelColumn.of("Bet Type", BettingPool::getBetType, 11),
                ExcelColumn.of("Takeout %", BettingPool::getTakeoutPct, 10),
                ExcelColumn.of("Currency", BettingPool::getCurrency, 9),
                ExcelColumn.of("Status", BettingPool::getStatus, 11),
                ExcelColumn.of("Opened (UTC)", BettingPool::getOpenedAt, 18),
                ExcelColumn.of("Closed (UTC)", BettingPool::getClosedAt, 18));
        excel.export(response, "betting-pools", "Betting Pools", columns,
                service.export(new PoolFilter(q, betType, status, from, to), pageable.getSort()));
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        BettingPool pool = service.get(id);
        List<WagerTicket> tickets = ticketService.ofPool(id);
        PoolSettlement settlement = ticketService.settlementOf(id);
        model.addAttribute("pool", pool);
        model.addAttribute("row", service.row(pool));
        model.addAttribute("tickets", tickets);
        model.addAttribute("labels", ticketService.selectionLabels(tickets));
        model.addAttribute("settlement", settlement);
        model.addAttribute("dividends", settlement == null ? List.of() : settlementService.dividends(settlement.getId()));
        return "wagering/pools/view";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo,
                         @RequestParam(name = "back", required = false) String back, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "SUSPEND" -> {
                    service.suspend(id, versionNo);
                    redirect.addFlashAttribute("success", "Pool suspended - no sales until resumed.");
                }
                case "RESUME" -> {
                    service.resume(id, versionNo);
                    redirect.addFlashAttribute("success", "Pool reopened for sales.");
                }
                case "CLOSE" -> {
                    service.close(id, versionNo);
                    redirect.addFlashAttribute("success", "Pool closed.");
                }
                case "VOID" -> {
                    int refunded = service.voidPool(id, versionNo);
                    redirect.addFlashAttribute("success", "Pool voided - " + refunded + " ticket(s) refunded.");
                }
                case "SETTLE" -> {
                    PoolResult r = settlementService.settlePool(id, versionNo);
                    redirect.addFlashAttribute("success", "Pool settled (" + r.settlement().getSettlementRef() + "): "
                            + r.winners() + " winning, " + r.losers() + " losing, " + r.refunded() + " refunded ticket(s)."
                            + (r.note() == null ? "" : " " + r.note()));
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        if ("race".equals(back)) {
            return "redirect:/races/" + service.get(id).getRace().getId();
        }
        return "redirect:/pools/" + id;
    }
}
