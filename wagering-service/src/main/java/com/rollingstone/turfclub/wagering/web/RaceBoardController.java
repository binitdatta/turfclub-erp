package com.rollingstone.turfclub.wagering.web;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.service.PoolService;
import com.rollingstone.turfclub.wagering.service.SettlementService;
import com.rollingstone.turfclub.wagering.service.SettlementService.PoolResult;

/** Race board: races with wagering totals; per race the pools, runners, sales and settlement. */
@Controller
@RequestMapping("/races")
public class RaceBoardController {

    private final PoolService poolService;
    private final SettlementService settlementService;

    public RaceBoardController(PoolService poolService, SettlementService settlementService) {
        this.poolService = poolService;
        this.settlementService = settlementService;
    }

    @GetMapping
    public String list(@RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model) {
        LocalDate start = from == null ? LocalDate.now(ZoneOffset.UTC).minusDays(7) : from;
        LocalDate end = to == null ? start.plusDays(45) : to;
        model.addAttribute("rows", poolService.races(start, end));
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        return "wagering/races/list";
    }

    @GetMapping("/{id}")
    public String board(@PathVariable("id") Long id, Model model) {
        RaceRef race = poolService.race(id);
        List<PoolService.PoolRow> pools = poolService.poolsOfRace(id);
        model.addAttribute("race", race);
        model.addAttribute("pools", pools);
        model.addAttribute("runners", poolService.runners(id));
        model.addAttribute("dividends", settlementService.dividendsOfRace(id));
        model.addAttribute("beforeOff", PoolService.beforeOff(race));
        model.addAttribute("venueNow", race.getMeeting().getVenue().localNow());
        model.addAttribute("missingPools", pools.size() < BetType.values().length);
        model.addAttribute("toSettle", pools.stream().anyMatch(p -> !p.pool().is(PoolStatus.SETTLED)
                && !p.pool().is(PoolStatus.VOID)));
        return "wagering/races/board";
    }

    @PostMapping("/{id}/pools")
    public String openPools(@PathVariable("id") Long id, @RequestParam(name = "betType", required = false) String betType,
                            RedirectAttributes redirect) {
        try {
            int opened = poolService.open(id, betType);
            redirect.addFlashAttribute("success", opened == 0 ? "Every pool is already open." : opened + " pool(s) opened.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/{id}/settle")
    public String settle(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            List<PoolResult> results = settlementService.settleRace(id);
            int winners = results.stream().mapToInt(PoolResult::winners).sum();
            int refunded = results.stream().mapToInt(PoolResult::refunded).sum();
            redirect.addFlashAttribute("success", results.size() + " pool(s) settled: " + winners + " winning ticket(s), "
                    + refunded + " refunded. Dividends are declared below.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }
}
