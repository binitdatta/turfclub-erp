package com.rollingstone.turfclub.prizes.web;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.prizes.domain.PrizeAward;
import com.rollingstone.turfclub.prizes.form.ScheduleForm;
import com.rollingstone.turfclub.prizes.service.AwardService;
import com.rollingstone.turfclub.prizes.service.AwardService.RaceTotals;
import com.rollingstone.turfclub.prizes.service.PayoutService;
import com.rollingstone.turfclub.prizes.service.ScheduleService;

/** Per race: prize schedule, prize money awards (calculate, approve, pay) and ticket payouts. */
@Controller
@RequestMapping("/races")
public class RacePrizeController {

    private final ScheduleService scheduleService;
    private final AwardService awardService;
    private final PayoutService payoutService;

    public RacePrizeController(ScheduleService scheduleService, AwardService awardService, PayoutService payoutService) {
        this.scheduleService = scheduleService;
        this.awardService = awardService;
        this.payoutService = payoutService;
    }

    @GetMapping
    public String list(@RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       Model model) {
        LocalDate start = from == null ? LocalDate.now(ZoneOffset.UTC).minusDays(30) : from;
        LocalDate end = to == null ? start.plusDays(60) : to;
        model.addAttribute("rows", scheduleService.races(start, end));
        model.addAttribute("from", start);
        model.addAttribute("to", end);
        return "prizes/races/list";
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        RaceRef race = scheduleService.race(id);
        List<PrizeAward> awards = awardService.ofRace(id);
        RaceTotals totals = awardService.totals(awards);
        model.addAttribute("race", race);
        model.addAttribute("schedule", scheduleService.ofRace(id));
        model.addAttribute("scheduleTotal", scheduleService.total(id));
        model.addAttribute("form", scheduleService.form(id));
        model.addAttribute("fixed", scheduleService.isFixed(id));
        model.addAttribute("awards", awards);
        model.addAttribute("totals", totals);
        model.addAttribute("payouts", payoutService.ofRace(id));
        return "prizes/races/view";
    }

    @PostMapping("/{id}/schedule")
    public String saveSchedule(@PathVariable("id") Long id, @ModelAttribute("form") ScheduleForm form, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("success", "Prize schedule saved - total " + scheduleService.save(id, form) + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/{id}/schedule/generate")
    public String generate(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            redirect.addFlashAttribute("success", "Prize schedule generated from the purse - total " + scheduleService.generate(id) + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/{id}/awards")
    public String awards(@PathVariable("id") Long id, @RequestParam("action") String action, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "CALCULATE" -> redirect.addFlashAttribute("success", awardService.calculate(id)
                        + " prize award line(s) calculated from the certified result - check and approve.");
                case "APPROVE" -> {
                    RaceTotals t = awardService.approveRace(id);
                    redirect.addFlashAttribute("success", "Prize money approved: gross " + t.gross() + ", withheld "
                            + t.withholding() + ", net " + t.net() + ".");
                }
                case "PAY" -> redirect.addFlashAttribute("success", awardService.payRace(id) + " prize award(s) paid.");
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/{id}/payouts")
    public String loadPayouts(@PathVariable("id") Long id, RedirectAttributes redirect) {
        try {
            int raised = payoutService.load(id);
            redirect.addFlashAttribute("success", raised == 0 ? "Every winning ticket already has a payout."
                    : raised + " ticket payout(s) raised from the winning tickets.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }
}
