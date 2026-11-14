package com.rollingstone.turfclub.hospitality.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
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
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.hospitality.domain.ClubEvent;
import com.rollingstone.turfclub.hospitality.domain.EventBooking;
import com.rollingstone.turfclub.hospitality.domain.EventStatus;
import com.rollingstone.turfclub.hospitality.form.BookingForm;
import com.rollingstone.turfclub.hospitality.form.EventForm;
import com.rollingstone.turfclub.hospitality.service.EventService;
import com.rollingstone.turfclub.hospitality.service.EventService.EventFilter;
import com.rollingstone.turfclub.hospitality.service.OutletService;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/** Club events: list with export, new / edit, event page with bookings and actions. */
@Controller
@RequestMapping("/events")
public class EventController {

    private final EventService service;
    private final OutletService outletService;
    private final ExcelExporter excel;

    public EventController(EventService service, OutletService outletService, ExcelExporter excel) {
        this.service = service;
        this.outletService = outletService;
        this.excel = excel;
    }

    @GetMapping
    public String list(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(size = 25, sort = "startAt") Pageable pageable, Model model) {
        EventFilter filter = new EventFilter(q, status, from, to);
        Page<ClubEvent> page = service.search(filter, pageable);
        model.addAttribute("page", page);
        model.addAttribute("booked", service.bookedByEvent(page.getContent()));
        model.addAttribute("filter", filter);
        model.addAttribute("statuses", EventStatus.values());
        return "hospitality/events/list";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                       @PageableDefault(sort = "startAt") Pageable pageable, HttpServletResponse response) throws IOException {
        List<ClubEvent> events = service.export(new EventFilter(q, status, from, to), pageable.getSort());
        Map<Long, Long> booked = service.bookedByEvent(events);
        List<ExcelColumn<ClubEvent>> columns = List.of(
                ExcelColumn.of("Code", ClubEvent::getEventCode, 22),
                ExcelColumn.of("Title", ClubEvent::getTitle, 32),
                ExcelColumn.of("Outlet", (ClubEvent e) -> e.getOutlet().getCode(), 10),
                ExcelColumn.of("Start (venue)", ClubEvent::getStartAt, 18),
                ExcelColumn.of("End (venue)", ClubEvent::getEndAt, 18),
                ExcelColumn.of("Capacity", ClubEvent::getCapacity, 9),
                ExcelColumn.of("Booked", (ClubEvent e) -> booked.getOrDefault(e.getId(), 0L), 8),
                ExcelColumn.of("Status", ClubEvent::getStatus, 11));
        excel.export(response, "club-events", "Club Events", columns, events);
    }

    @GetMapping("/new")
    public String create(Model model) {
        EventForm form = new EventForm();
        form.setStartAt(service.now().toLocalDate().plusDays(14).atTime(19, 0));
        form.setEndAt(form.getStartAt().plusHours(3));
        form.setCapacity(50);
        return form(form, null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable("id") Long id, Model model) {
        ClubEvent event = service.get(id);
        return form(service.form(event), event, model);
    }

    @PostMapping
    public String save(@Valid @ModelAttribute("form") EventForm form, BindingResult binding, Model model, RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
        try {
            ClubEvent event = service.save(form);
            redirect.addFlashAttribute("success", "Event " + event.getEventCode() + " saved (" + event.getStatus() + ").");
            return "redirect:/events/" + event.getId();
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            binding.reject("db", DbErrors.friendlyMessage(ex));
            return form(form, form.getId() == null ? null : service.get(form.getId()), model);
        }
    }

    @GetMapping("/{id}")
    public String view(@PathVariable("id") Long id, Model model) {
        ClubEvent event = service.get(id);
        model.addAttribute("event", event);
        model.addAttribute("bookings", service.bookings(id));
        model.addAttribute("booked", service.booked(id));
        model.addAttribute("price", service.price(event));
        model.addAttribute("bookingForm", new BookingForm());
        return "hospitality/events/view";
    }

    @PostMapping("/{id}/status")
    public String status(@PathVariable("id") Long id, @RequestParam("action") String action,
                         @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            ClubEvent e = service.change(id, versionNo, action);
            redirect.addFlashAttribute("success", "Event " + e.getStatus() + ".");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/events/" + id;
    }

    @PostMapping("/{id}/bookings")
    public String book(@PathVariable("id") Long id, @Valid @ModelAttribute("bookingForm") BookingForm form, BindingResult binding,
                       RedirectAttributes redirect) {
        if (binding.hasErrors()) {
            redirect.addFlashAttribute("error", "Enter 1 or more attendees.");
            return "redirect:/events/" + id;
        }
        try {
            EventBooking b = service.book(id, form);
            redirect.addFlashAttribute("success", b.getAttendees() + " place(s) held (" + b.getReference() + ") - confirm to charge.");
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/events/" + id;
    }

    @PostMapping("/{id}/bookings/{bookingId}")
    public String booking(@PathVariable("id") Long id, @PathVariable("bookingId") Long bookingId, @RequestParam("action") String action,
                          @RequestParam(name = "versionNo", required = false) Long versionNo, RedirectAttributes redirect) {
        try {
            switch (action) {
                case "CONFIRM" -> {
                    EventBooking b = service.confirm(bookingId, versionNo);
                    redirect.addFlashAttribute("success", b.getReference() + " confirmed (EVENT_BOOKING sent to the GL).");
                }
                case "CANCEL" -> {
                    EventBooking b = service.cancel(bookingId, versionNo);
                    redirect.addFlashAttribute("success", b.getReference() + " cancelled - places released.");
                }
                case "ATTENDED" -> {
                    service.attended(bookingId, versionNo);
                    redirect.addFlashAttribute("success", "Marked attended.");
                }
                default -> redirect.addFlashAttribute("error", "Unknown action " + action);
            }
        } catch (DataAccessException | IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/events/" + id;
    }

    private String form(EventForm form, ClubEvent event, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("event", event);
        model.addAttribute("outlets", outletService.all());
        return "hospitality/events/form";
    }
}
