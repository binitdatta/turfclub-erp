package com.rollingstone.turfclub.wagering.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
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

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.TicketStatus;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.form.TicketForm;
import com.rollingstone.turfclub.wagering.service.PoolService;
import com.rollingstone.turfclub.wagering.service.TicketService;
import com.rollingstone.turfclub.wagering.service.TicketService.Sale;
import com.rollingstone.turfclub.wagering.service.TicketService.SaleRequest;
import com.rollingstone.turfclub.wagering.service.TicketService.TicketFilter;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Tickets: grid with export, the sales window (one ticket per submit, idempotent) and the ticket page. */
@Controller
@RequestMapping("/tickets")
public class TicketController {

    private final TicketService service;
    private final PoolService poolService;
    private final RefDataService refData;
    private final ExcelExporter excel;

    public TicketController(TicketService service, PoolService poolService, RefDataService refData, ExcelExporter excel) {
        this.service = service;
        this.poolService = poolService;
        this.refData = refData;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "channel", required = false) String channel,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "soldAt", direction = Sort.Direction.DESC) Pageable pageable,
                       Model model) {
        TicketFilter filter = new TicketFilter(q, betType, status, channel, from, to);
        Page<WagerTicket> page = service.search(filter, pageable);
        model.addAttribute("page", page);
        model.addAttribute("labels", service.selectionLabels(page.getContent()));
        model.addAttribute("filter", filter);
        model.addAttribute("betTypes", BetType.values());
        model.addAttribute("statuses", TicketStatus.values());
        model.addAttribute("channels", refData.options(TicketService.CHANNEL_DOMAIN));
        return "wagering/tickets/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "betType", required = false) String betType,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "channel", required = false) String channel,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "soldAt", direction = Sort.Direction.DESC) Pageable pageable,
                       HttpServletResponse response) throws IOException {
        List<WagerTicket> tickets = service.export(new TicketFilter(q, betType, status, channel, from, to), pageable.getSort());
        java.util.Map<Long, String> labels = service.selectionLabels(tickets);
        List<ExcelColumn<WagerTicket>> columns = List.of(
                ExcelColumn.of("Ticket", WagerTicket::getTicketNumber, 18),
                ExcelColumn.of("Sold (UTC)", WagerTicket::getSoldAt, 18),
                ExcelColumn.of("Meeting", (WagerTicket t) -> t.getPool().getRace().getMeeting().getMeetingCode(), 18),
                ExcelColumn.of("Race", (WagerTicket t) -> t.getPool().getRace().getLabel(), 28),
                ExcelColumn.of("Bet Type", (WagerTicket t) -> t.getPool().getBetType(), 11),
                ExcelColumn.of("Selection", (WagerTicket t) -> labels.get(t.getId()), 40),
                ExcelColumn.of("Stake", WagerTicket::getStakeAmount, 12),
                ExcelColumn.of("Currency", WagerTicket::getCurrency, 9),
                ExcelColumn.of("Channel", WagerTicket::getChannel, 12),
                ExcelColumn.of("Purchaser", (WagerTicket t) -> t.getPurchaser() == null ? "" : t.getPurchaser().getLabel(), 28),
                ExcelColumn.of("Status", WagerTicket::getStatus, 10),
                ExcelColumn.of("Sold By", WagerTicket::getCreatedBy, 16));
        excel.export(response, "wager-tickets", "Wager Tickets", columns, tickets);
    }

    @GetMapping("/new")
    public String create(@RequestParam("raceId") Long raceId, @RequestParam(name = "betType", required = false) String betType,
                         Model model) {
        TicketForm form = new TicketForm();
        form.setRaceId(raceId);
        form.setBetType(betType == null || betType.isBlank() ? BetType.WIN.name() : BetType.parse(betType).name());
        form.setChannel("ON_COURSE");
        return form(form, model);
    }

    @PostMapping
    public String sell(@Valid @ModelAttribute("form") TicketForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, model);
        }
        try {
            BetType type = BetType.parse(form.getBetType());
            Sale sale = service.sell(new SaleRequest(form.getRaceId(), type.name(), form.entryIds(type.getSelections()),
                    form.getStake(), form.getChannel(), form.getPurchaserPartyId(), form.getIdempotencyKey()));
            WagerTicket t = sale.ticket();
            redirect.addFlashAttribute(sale.repeated() ? "warning" : "success", sale.repeated()
                    ? "This sale was already made - ticket " + t.getTicketNumber() + " (no second ticket sold)."
                    : "Ticket " + t.getTicketNumber() + " sold: " + t.getStakeAmount() + " " + t.getCurrency() + ".");
            return "redirect:/tickets/" + t.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        WagerTicket ticket = service.get(id);
        model.addAttribute("ticket", ticket);
        model.addAttribute("selections", service.selections(id));
        model.addAttribute("winner", service.winner(id));
        return "wagering/tickets/view";
    }

    private String form(TicketForm form, Model model) {
        if (form.getIdempotencyKey() == null || form.getIdempotencyKey().isBlank()) {
            form.setIdempotencyKey(UUID.randomUUID().toString());
        }
        RaceRef race = poolService.race(form.getRaceId());
        model.addAttribute("form", form);
        model.addAttribute("race", race);
        model.addAttribute("pools", poolService.poolsOfRace(race.getId()));
        model.addAttribute("runners", poolService.liveRunners(race.getId()));
        model.addAttribute("betTypes", BetType.values());
        model.addAttribute("channels", refData.options(TicketService.CHANNEL_DOMAIN));
        model.addAttribute("beforeOff", PoolService.beforeOff(race));
        return "wagering/tickets/form";
    }
}
