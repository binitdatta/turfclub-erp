package com.rollingstone.turfclub.racing.web;

import java.math.BigDecimal;

import org.springframework.dao.DataAccessException;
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

import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.form.EntryForm;
import com.rollingstone.turfclub.racing.form.OfficialForm;
import com.rollingstone.turfclub.racing.form.ResultsForm;
import com.rollingstone.turfclub.racing.service.EntryService;
import com.rollingstone.turfclub.racing.service.RaceService;
import com.rollingstone.turfclub.racing.service.RacingSettings;
import com.rollingstone.turfclub.racing.service.ResultService;

import jakarta.validation.Valid;

/** One race: runners (enter / rider / scratch), officials, declare / start / cancel, results and certification. */
@Controller
@RequestMapping("/races/{id}")
public class RaceController {

    private final RaceService raceService;
    private final EntryService entryService;
    private final ResultService resultService;
    private final RacingSettings settings;

    public RaceController(RaceService raceService, EntryService entryService, ResultService resultService,
                          RacingSettings settings) {
        this.raceService = raceService;
        this.entryService = entryService;
        this.resultService = resultService;
        this.settings = settings;
    }

    @GetMapping
    public String view(@PathVariable("id") Long id, Model model) {
        Race race = raceService.get(id);
        model.addAttribute("race", race);
        model.addAttribute("meeting", race.getMeeting());
        model.addAttribute("runners", raceService.runners(id));
        model.addAttribute("officials", raceService.officials(id));
        model.addAttribute("results", resultService.ofRace(id));
        model.addAttribute("scratchDeadline", entryService.scratchDeadline(race));
        model.addAttribute("venueNow", settings.venueNow(race.getMeeting().getVenue()));
        if (!model.containsAttribute("entryForm")) {
            model.addAttribute("entryForm", new EntryForm());
        }
        if (!model.containsAttribute("officialForm")) {
            model.addAttribute("officialForm", new OfficialForm());
        }
        return "racing/races/view";
    }

    @PostMapping("/entries")
    public String enter(@PathVariable("id") Long id, @Valid @ModelAttribute("entryForm") EntryForm form, BindingResult binding,
                        RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", binding.getAllErrors().get(0).getDefaultMessage());
            redirect.addFlashAttribute("entryForm", form);
            return "redirect:/races/" + id;
        }
        try {
            EntryService.EntryResult result = entryService.enter(id, form);
            RaceEntry entry = result.entry();
            redirect.addFlashAttribute("success", entry.getHorse().getRegisteredName() + " entered with saddlecloth "
                    + entry.getSaddleclothNo() + ". " + result.feeMessage());
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
            redirect.addFlashAttribute("entryForm", form);
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/entries/{entryId}/rider")
    public String rider(@PathVariable("id") Long id, @PathVariable("entryId") Long entryId,
                        @RequestParam(name = "jockeyPartyId", required = false) Long jockeyId,
                        @RequestParam(name = "carriedWeightKg", required = false) BigDecimal weight,
                        @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            RaceEntry entry = entryService.changeRider(id, entryId, jockeyId, weight, versionNo);
            redirect.addFlashAttribute("success", entry.getHorse().getRegisteredName() + ": rider "
                    + (entry.getJockey() == null ? "to be named" : entry.getJockey().getDisplayName())
                    + (entry.getCarriedWeightKg() == null ? "" : ", " + entry.getCarriedWeightKg() + " kg"));
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/entries/{entryId}/scratch")
    public String scratch(@PathVariable("id") Long id, @PathVariable("entryId") Long entryId,
                          @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            RaceEntry entry = entryService.scratch(id, entryId, versionNo);
            redirect.addFlashAttribute("success", entry.getHorse().getRegisteredName() + " scratched (entry fee is not refunded).");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "DECLARE" -> {
                    RaceService.DeclareResult result = raceService.declare(id, versionNo);
                    redirect.addFlashAttribute("success", "Field of " + result.runners() + " declared and drawn."
                            + (result.purseMessage() == null ? "" : " " + result.purseMessage() + "."));
                }
                case "START" -> {
                    raceService.start(id, versionNo);
                    redirect.addFlashAttribute("success", "They're off - record the result when the race is run.");
                }
                case "CANCEL" -> {
                    raceService.cancel(id, versionNo);
                    redirect.addFlashAttribute("success", "Race cancelled; runners scratched.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/officials")
    public String addOfficial(@PathVariable("id") Long id, @Valid @ModelAttribute("officialForm") OfficialForm form,
                              BindingResult binding, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", binding.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/races/" + id;
        }
        try {
            raceService.addOfficial(id, form);
            redirect.addFlashAttribute("success", "Official assigned.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @PostMapping("/officials/{officialId}/delete")
    public String removeOfficial(@PathVariable("id") Long id, @PathVariable("officialId") Long officialId,
                                 RedirectAttributes redirect) {
        try {
            raceService.removeOfficial(id, officialId);
            redirect.addFlashAttribute("success", "Official removed.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/races/" + id;
    }

    @GetMapping("/results")
    public String resultsForm(@PathVariable("id") Long id, Model model) {
        Race race = raceService.get(id);
        return results(race, resultService.form(race), model);
    }

    @PostMapping("/results")
    public String saveResults(@PathVariable("id") Long id, @Valid @ModelAttribute("form") ResultsForm form,
                              BindingResult binding, @RequestParam(name = "certify", required = false) String certify,
                              Model model, RedirectAttributes redirect) {
        Race race = raceService.get(id);
        if (binding.hasErrors()) {
            return results(race, form, model);
        }
        try {
            int saved = resultService.saveProvisional(id, form);
            if (certify != null) {
                Race official = resultService.certify(id, raceService.get(id).getVersionNo());
                redirect.addFlashAttribute("success", official.getLabel() + " is OFFICIAL - results certified and locked.");
                return "redirect:/races/" + id;
            }
            redirect.addFlashAttribute("success", saved + " provisional result(s) saved - certify when the stewards confirm.");
            return "redirect:/races/" + id + "/results";
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return results(race, form, model);
        }
    }

    private String results(Race race, ResultsForm form, Model model) {
        model.addAttribute("race", race);
        model.addAttribute("meeting", race.getMeeting());
        model.addAttribute("form", form);
        model.addAttribute("officials", raceService.officials(race.getId()));
        return "racing/races/results";
    }
}
