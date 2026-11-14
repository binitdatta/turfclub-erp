package com.rollingstone.turfclub.core.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.core.domain.BusinessCalendarDay;
import com.rollingstone.turfclub.core.domain.Venue;
import com.rollingstone.turfclub.core.form.CalendarDayForm;
import com.rollingstone.turfclub.core.repository.BusinessCalendarRepository;

@Service
@Transactional(readOnly = true)
public class CalendarService {

    private final BusinessCalendarRepository repository;
    private final VenueService venueService;

    public CalendarService(BusinessCalendarRepository repository, VenueService venueService) {
        this.repository = repository;
        this.venueService = venueService;
    }

    public List<BusinessCalendarDay> month(Long venueId, YearMonth month) {
        return repository.findRange(venueId, month.atDay(1), month.atEndOfMonth());
    }

    public BusinessCalendarDay get(Long id) {
        return repository.findWithVenue(id).orElseThrow(() -> new NotFoundException("Calendar day " + id));
    }

    @Transactional
    public BusinessCalendarDay update(CalendarDayForm form) {
        BusinessCalendarDay day = get(form.getId());
        day.assertVersion(form.getVersionNo());
        day.setOpenForBusiness(form.isOpenForBusiness());
        day.setNotes(form.getNotes());
        return repository.save(day);
    }

    /**
     * Creates the missing days of a month. Race days (open, note "Race day") fall on the selected
     * weekdays; every other day is open for training/club use.
     */
    @Transactional
    public int generate(Long venueId, YearMonth month, Set<DayOfWeek> raceDays) {
        Venue venue = venueService.get(venueId);
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        Set<LocalDate> existing = new HashSet<>(repository.findExistingDates(venueId, from, to));
        int created = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (existing.contains(date)) {
                continue;
            }
            BusinessCalendarDay day = new BusinessCalendarDay();
            day.setVenue(venue);
            day.setBusinessDate(date);
            day.setOpenForBusiness(Boolean.TRUE);
            day.setNotes(raceDays.contains(date.getDayOfWeek()) ? "Race day" : "Training / club open");
            repository.save(day);
            created++;
        }
        return created;
    }
}
