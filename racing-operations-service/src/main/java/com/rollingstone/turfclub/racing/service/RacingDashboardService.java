package com.rollingstone.turfclub.racing.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.RaceStatus;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;
import com.rollingstone.turfclub.racing.repository.RaceMeetingRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;
import com.rollingstone.turfclub.racing.repository.RaceResultRepository;

@Service
@Transactional(readOnly = true)
public class RacingDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final RaceMeetingRepository meetingRepository;
    private final RaceRepository raceRepository;
    private final RaceEntryRepository entryRepository;
    private final RaceResultRepository resultRepository;
    private final LookupService lookups;
    private final RacingSettings settings;

    public RacingDashboardService(RaceMeetingRepository meetingRepository, RaceRepository raceRepository,
                                  RaceEntryRepository entryRepository, RaceResultRepository resultRepository,
                                  LookupService lookups, RacingSettings settings) {
        this.lookups = lookups;
        this.settings = settings;
        this.meetingRepository = meetingRepository;
        this.raceRepository = raceRepository;
        this.entryRepository = entryRepository;
        this.resultRepository = resultRepository;
    }

    /** Today at the club (time zone of the first venue, e.g. America/Chicago). */
    public LocalDate today() {
        List<VenueRef> venues = lookups.venues();
        return settings.venueNow(venues.isEmpty() ? null : venues.get(0)).toLocalDate();
    }

    public List<Stat> stats() {
        LocalDate today = today();
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Meetings next 30 days", meetingRepository.findBetween(today, today.plusDays(30)).size(), "bi-calendar-event", "/meetings"));
        stats.add(new Stat("Races today", raceRepository.findOnDay(today).size(), "bi-flag", "/meetings?from=" + today + "&to=" + today));
        stats.add(new Stat("Open for entries", raceRepository.countByStatus(RaceStatus.SCHEDULED.name()), "bi-pencil-square", "/meetings?status=OPEN"));
        stats.add(new Stat("Runners entered (upcoming)", entryRepository.countUpcoming(today), "bi-award", "/race-card?from=" + today));
        stats.add(new Stat("Running - awaiting result", raceRepository.countByStatus(RaceStatus.RUNNING.name()), "bi-stopwatch", "/meetings?status=OPEN"));
        stats.add(new Stat("Official results (30 days)", resultRepository.countOfficialSince(today.minusDays(30)), "bi-trophy", "/results"));
        return stats;
    }

    public List<RaceMeeting> upcoming() {
        LocalDate today = today();
        return meetingRepository.findBetween(today, today.plusDays(60));
    }

    public List<Race> running() {
        return raceRepository.findByStatus(RaceStatus.RUNNING.name());
    }
}
