package com.rollingstone.turfclub.racing.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Pageable;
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
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.racing.domain.MeetingStatus;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.Surface;
import com.rollingstone.turfclub.racing.form.MeetingForm;
import com.rollingstone.turfclub.racing.form.RaceForm;
import com.rollingstone.turfclub.racing.service.MeetingService;
import com.rollingstone.turfclub.racing.service.MeetingService.MeetingFilter;
import com.rollingstone.turfclub.racing.service.RaceCardService;
import com.rollingstone.turfclub.racing.service.RaceService;
import com.rollingstone.turfclub.racing.service.RacingSettings;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Race meetings: grid, new meeting, meeting page (race card), status actions, race maintenance, printable card. */
@Controller
@RequestMapping("/meetings")
public class MeetingController {

    private final MeetingService service;
    private final RaceService raceService;
    private final RaceCardService cardService;
    private final RacingSettings settings;
    private final LookupService lookups;
    private final ExcelExporter excel;

    public MeetingController(MeetingService service, RaceService raceService, RaceCardService cardService,
                             RacingSettings settings, LookupService lookups, ExcelExporter excel) {
        this.service = service;
        this.raceService = raceService;
        this.cardService = cardService;
        this.settings = settings;
        this.lookups = lookups;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "venueId", required = false) Long venueId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "meetingDate") Pageable pageable, Model model) {
        MeetingFilter filter = new MeetingFilter(q, venueId, status, from, to);
        model.addAttribute("page", service.search(filter, pageable));
        model.addAttribute("filter", filter);
        model.addAttribute("venues", lookups.venues());
        model.addAttribute("statuses", MeetingStatus.values());
        return "racing/meetings/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "venueId", required = false) Long venueId,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "meetingDate") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ExcelColumn<RaceMeeting>> columns = List.of(
                ExcelColumn.of("Meeting", RaceMeeting::getMeetingCode, 20),
                ExcelColumn.of("Date", RaceMeeting::getMeetingDate, 12),
                ExcelColumn.of("Venue", (RaceMeeting m) -> m.getVenue().getLabel(), 28),
                ExcelColumn.of("Status", RaceMeeting::getStatus, 12),
                ExcelColumn.of("Updated By", RaceMeeting::getUpdatedBy, 16),
                ExcelColumn.of("Updated At", RaceMeeting::getUpdatedAt, 18));
        excel.export(response, "race-meetings", "Race Meetings", columns,
                service.export(new MeetingFilter(q, venueId, status, from, to), pageable.getSort()));
    }

    @GetMapping("/new")
    public String create(Model model) {
        MeetingForm form = new MeetingForm();
        if (!lookups.venues().isEmpty()) {
            form.setVenueId(lookups.venues().get(0).getId());
        }
        return meetingForm(form, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") MeetingForm form, BindingResult binding, Model model,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return meetingForm(form, model);
        }
        try {
            RaceMeeting meeting = service.create(form);
            redirect.addFlashAttribute("success", "Meeting " + meeting.getMeetingCode() + " planned - add its races, then publish the card.");
            return "redirect:/meetings/" + meeting.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return meetingForm(form, model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        RaceMeeting meeting = service.get(id);
        model.addAttribute("meeting", meeting);
        model.addAttribute("card", cardService.card(meeting));
        model.addAttribute("venueNow", settings.venueNow(meeting.getVenue()));
        return "racing/meetings/view";
    }

    @GetMapping("/{id}/print")
    public String print(@PathVariable("id") Long id, Model model) {
        RaceMeeting meeting = service.get(id);
        model.addAttribute("meeting", meeting);
        model.addAttribute("card", cardService.card(meeting));
        return "racing/meetings/print";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "OPEN" -> {
                    service.open(id, versionNo);
                    redirect.addFlashAttribute("success", "Race card published - the meeting is OPEN.");
                }
                case "COMPLETE" -> {
                    service.complete(id, versionNo);
                    redirect.addFlashAttribute("success", "Meeting completed.");
                }
                case "CANCEL" -> {
                    int races = service.cancel(id, versionNo);
                    redirect.addFlashAttribute("success", "Meeting cancelled with " + races + " race(s); declared purses released.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/meetings/" + id;
    }

    @GetMapping("/{id}/races/new")
    public String newRace(@PathVariable("id") Long id, Model model) {
        RaceMeeting meeting = service.get(id);
        RaceForm form = new RaceForm();
        form.setSurface(Surface.TURF.name());
        List<Race> races = raceService.ofMeeting(id);
        form.setStartTime(races.isEmpty() ? java.time.LocalTime.of(13, 0)
                : races.get(races.size() - 1).getScheduledStart().toLocalTime().plusMinutes(35));
        form.setDistanceM(1200);
        return raceForm(meeting, form, null, model);
    }

    @GetMapping("/{id}/races/{raceId}/edit")
    public String editRace(@PathVariable("id") Long id, @PathVariable("raceId") Long raceId, Model model) {
        Race race = raceService.get(raceId);
        return raceForm(service.get(id), RaceForm.from(race), race, model);
    }

    @PostMapping("/{id}/races")
    public String saveRace(@PathVariable("id") Long id, @Valid @ModelAttribute("form") RaceForm form, BindingResult binding,
                           Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return raceForm(service.get(id), form, form.getId() == null ? null : raceService.get(form.getId()), model);
        }
        try {
            Race race = raceService.save(id, form);
            redirect.addFlashAttribute("success", race.getLabel() + " saved (" + race.getScheduledStart().toLocalTime() + ")");
            return "redirect:/meetings/" + id;
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return raceForm(service.get(id), form, form.getId() == null ? null : raceService.get(form.getId()), model);
        }
    }

    private String meetingForm(MeetingForm form, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("venues", lookups.venues());
        return "racing/meetings/form";
    }

    private String raceForm(RaceMeeting meeting, RaceForm form, Race race, Model model) {
        model.addAttribute("meeting", meeting);
        model.addAttribute("form", form);
        model.addAttribute("race", race);
        model.addAttribute("surfaces", Surface.values());
        return "racing/races/form";
    }
}
