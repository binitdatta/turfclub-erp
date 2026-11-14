package com.rollingstone.turfclub.hospitality.web;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.rollingstone.turfclub.common.security.ModuleAccess;
import com.rollingstone.turfclub.hospitality.domain.ClubEvent;
import com.rollingstone.turfclub.hospitality.service.EventService;
import com.rollingstone.turfclub.hospitality.service.HospitalityDashboardService;
import com.rollingstone.turfclub.hospitality.service.ReservationService;

@Controller
public class HospitalityHomeController {

    /** Typeahead option for the member picker (same shape as /lookup/parties). */
    public record Option(Long id, String label, String type) {
    }

    private final HospitalityDashboardService dashboardService;
    private final ReservationService reservationService;
    private final EventService eventService;
    private final ModuleAccess access;

    public HospitalityHomeController(HospitalityDashboardService dashboardService, ReservationService reservationService,
                                     EventService eventService, ModuleAccess access) {
        this.dashboardService = dashboardService;
        this.reservationService = reservationService;
        this.eventService = eventService;
        this.access = access;
    }

    @GetMapping("/")
    public String home(Model model) {
        if (access.canView()) {
            List<ClubEvent> events = dashboardService.upcomingEvents();
            model.addAttribute("stats", dashboardService.stats());
            model.addAttribute("reservations", dashboardService.todaysReservations());
            model.addAttribute("events", events);
            model.addAttribute("booked", eventService.bookedByEvent(events));
            model.addAttribute("today", dashboardService.today());
        }
        return "hospitality/home";
    }

    /** Member picker: [{id, label, type}] for data-lookup="/lookup/members". */
    @GetMapping("/lookup/members")
    @ResponseBody
    public List<Option> members(@RequestParam(name = "q", defaultValue = "") String q) {
        return reservationService.memberLookup(q).stream()
                .map(m -> new Option(m.getId(), m.getLabel(), m.getStatus())).collect(Collectors.toList());
    }
}
