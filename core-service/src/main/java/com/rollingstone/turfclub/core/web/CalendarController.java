package com.rollingstone.turfclub.core.web;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rollingstone.turfclub.common.excel.ExcelColumn;
import com.rollingstone.turfclub.common.excel.ExcelExporter;
import com.rollingstone.turfclub.common.persistence.DbErrors;
import com.rollingstone.turfclub.core.domain.BusinessCalendarDay;
import com.rollingstone.turfclub.core.domain.Venue;
import com.rollingstone.turfclub.core.form.CalendarDayForm;
import com.rollingstone.turfclub.core.service.CalendarService;
import com.rollingstone.turfclub.core.service.VenueService;

import jakarta.servlet.http.HttpServletResponse;

/** Business calendar per venue and month: grid of days with inline open/closed + notes editing. */
@Controller
@RequestMapping("/calendar")
public class CalendarController {

    private final CalendarService service;
    private final VenueService venueService;
    private final ExcelExporter excel;

    public CalendarController(CalendarService service, VenueService venueService, ExcelExporter excel) {
        this.service = service;
        this.venueService = venueService;
        this.excel = excel;
    }

    @GetMapping
    public String month(@RequestParam(name = "venueId", required = false) Long venueId,
                        @RequestParam(name = "month", required = false) String month, Model model) {
        List<Venue> venues = venueService.all();
        Long selected = venueId != null ? venueId : (venues.isEmpty() ? null : venues.get(0).getId());
        YearMonth ym = parse(month);
        model.addAttribute("venues", venues);
        model.addAttribute("venueId", selected);
        model.addAttribute("month", ym.toString());
        model.addAttribute("monthLabel", ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear());
        model.addAttribute("prevMonth", ym.minusMonths(1).toString());
        model.addAttribute("nextMonth", ym.plusMonths(1).toString());
        model.addAttribute("days", selected == null ? List.of() : service.month(selected, ym));
        model.addAttribute("weekdays", DayOfWeek.values());
        return "core/calendar/month";
    }

    @GetMapping("/export")
    public void export(@RequestParam(name = "venueId") Long venueId,
                       @RequestParam(name = "month", required = false) String month,
                       HttpServletResponse response) throws IOException {
        YearMonth ym = parse(month);
        List<ExcelColumn<BusinessCalendarDay>> columns = List.of(
                ExcelColumn.of("Venue", (BusinessCalendarDay d) -> d.getVenue().getCode(), 12),
                ExcelColumn.of("Date", BusinessCalendarDay::getBusinessDate, 14),
                ExcelColumn.of("Weekday", (BusinessCalendarDay d) -> d.getBusinessDate().getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH), 10),
                ExcelColumn.of("Open", BusinessCalendarDay::getOpenForBusiness, 8),
                ExcelColumn.of("Notes", BusinessCalendarDay::getNotes, 40));
        excel.export(response, "calendar-" + ym, "Business Calendar " + ym, columns, service.month(venueId, ym));
    }

    @PostMapping("/day")
    public String updateDay(CalendarDayForm form, @RequestParam(name = "venueId") Long venueId,
                            @RequestParam(name = "month") String month, RedirectAttributes redirect) {
        try {
            BusinessCalendarDay day = service.update(form);
            redirect.addFlashAttribute("success", "Updated " + day.getBusinessDate());
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("error", DbErrors.friendlyMessage(ex));
        }
        return "redirect:/calendar?venueId=" + venueId + "&month=" + month;
    }

    @PostMapping("/generate")
    public String generate(@RequestParam(name = "venueId") Long venueId,
                           @RequestParam(name = "month") String month,
                           @RequestParam(name = "raceDays", required = false) List<DayOfWeek> raceDays,
                           RedirectAttributes redirect) {
        YearMonth ym = parse(month);
        Set<DayOfWeek> selected = raceDays == null || raceDays.isEmpty()
                ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(raceDays);
        int created = service.generate(venueId, ym, selected);
        redirect.addFlashAttribute("success", created == 0
                ? "Every day of " + ym + " already exists" : "Created " + created + " calendar days for " + ym);
        return "redirect:/calendar?venueId=" + venueId + "&month=" + ym;
    }

    private static YearMonth parse(String month) {
        try {
            return month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month);
        } catch (java.time.format.DateTimeParseException ex) {
            return YearMonth.now();
        }
    }
}
