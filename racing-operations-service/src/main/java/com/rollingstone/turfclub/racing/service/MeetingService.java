package com.rollingstone.turfclub.racing.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.VenueRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.racing.domain.MeetingStatus;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.RaceStatus;
import com.rollingstone.turfclub.racing.form.MeetingForm;
import com.rollingstone.turfclub.racing.repository.RaceMeetingRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;

import jakarta.persistence.EntityManager;

/**
 * Race meetings. A meeting is created only on an OPEN day of the venue's business calendar (Core), never in
 * the past, at most one live meeting per venue and day (trg_race_meeting_day_*).
 * PLANNED -> OPEN (card published, needs a race) -> COMPLETED (every race OFFICIAL or CANCELLED);
 * PLANNED / OPEN -> CANCELLED (cancels every race, releasing declared purses).
 */
@Service
@Transactional(readOnly = true)
public class MeetingService {

    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    public record MeetingFilter(String q, Long venueId, String status, LocalDate from, LocalDate to) {
    }

    private final RaceMeetingRepository repository;
    private final RaceRepository raceRepository;
    private final RaceService raceService;
    private final RacingSettings settings;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;

    public MeetingService(RaceMeetingRepository repository, RaceRepository raceRepository, RaceService raceService,
                          RacingSettings settings, JdbcTemplate jdbc, EntityManager entityManager) {
        this.repository = repository;
        this.raceRepository = raceRepository;
        this.raceService = raceService;
        this.settings = settings;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
    }

    public Page<RaceMeeting> search(MeetingFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<RaceMeeting> export(MeetingFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public RaceMeeting get(Long id) {
        return repository.findWithVenue(id).orElseThrow(() -> new NotFoundException("Race meeting " + id));
    }

    public List<RaceMeeting> between(LocalDate from, LocalDate to) {
        return repository.findBetween(from, to);
    }

    /** True when the venue's business calendar has the day as open. */
    public boolean isOpenBusinessDay(Long venueId, LocalDate day) {
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM enterprise_core.business_calendar "
                + "WHERE venue_id = ? AND business_date = ? AND is_open = TRUE", Integer.class, venueId, day);
        return open != null && open > 0;
    }

    @Transactional
    public RaceMeeting create(MeetingForm form) {
        VenueRef venue = entityManager.find(VenueRef.class, form.getVenueId());
        if (venue == null) {
            throw new IllegalArgumentException("Venue " + form.getVenueId() + " does not exist.");
        }
        LocalDate day = form.getMeetingDate();
        if (day.isBefore(settings.venueNow(venue).toLocalDate())) {
            throw new IllegalArgumentException("A race meeting cannot be created in the past.");
        }
        if (!isOpenBusinessDay(venue.getId(), day)) {
            throw new IllegalArgumentException(day + " is not an open business day at " + venue.getCode()
                    + " - open it under Core > Business Calendar first.");
        }
        if (repository.countLive(venue.getId(), day) > 0) {
            throw new IllegalArgumentException(venue.getCode() + " already has a race meeting on " + day + ".");
        }
        RaceMeeting meeting = new RaceMeeting();
        meeting.setVenue(venue);
        meeting.setMeetingDate(day);
        meeting.setMeetingCode(venue.getCode() + "-" + day.format(CODE_DATE) + suffix(venue.getId(), day));
        return repository.save(meeting);
    }

    /** A cancelled meeting keeps its code; a replacement on the same day gets "-2", "-3" ... */
    private String suffix(Long venueId, LocalDate day) {
        Integer previous = jdbc.queryForObject("SELECT COUNT(*) FROM racing_operations.race_meeting "
                + "WHERE venue_id = ? AND meeting_date = ?", Integer.class, venueId, day);
        return previous == null || previous == 0 ? "" : "-" + (previous + 1);
    }

    @Transactional
    public RaceMeeting open(Long id, Long expectedVersion) {
        RaceMeeting meeting = lock(id, expectedVersion);
        if (meeting.statusEnum() != MeetingStatus.PLANNED) {
            throw new IllegalStateException("Only a PLANNED meeting can be opened.");
        }
        boolean hasRace = raceRepository.findByMeeting(id).stream().anyMatch(r -> !r.is(RaceStatus.CANCELLED));
        if (!hasRace) {
            throw new IllegalStateException("Add at least one race before publishing the race card.");
        }
        meeting.setStatus(MeetingStatus.OPEN.name());
        return repository.save(meeting);
    }

    @Transactional
    public RaceMeeting complete(Long id, Long expectedVersion) {
        RaceMeeting meeting = lock(id, expectedVersion);
        if (meeting.statusEnum() != MeetingStatus.OPEN) {
            throw new IllegalStateException("Only an OPEN meeting can be completed.");
        }
        for (Race race : raceRepository.findByMeeting(id)) {
            if (!race.is(RaceStatus.OFFICIAL) && !race.is(RaceStatus.CANCELLED)) {
                throw new IllegalStateException(race.getLabel() + " is " + race.getStatus()
                        + " - every race must be OFFICIAL or CANCELLED.");
            }
        }
        meeting.setStatus(MeetingStatus.COMPLETED.name());
        return repository.save(meeting);
    }

    /** Cancels the meeting and every race not yet run; returns how many races were cancelled. */
    @Transactional
    public int cancel(Long id, Long expectedVersion) {
        RaceMeeting meeting = lock(id, expectedVersion);
        if (!meeting.isEditable()) {
            throw new IllegalStateException("A " + meeting.getStatus() + " meeting cannot be cancelled.");
        }
        List<Race> races = raceRepository.findByMeeting(id);
        for (Race race : races) {
            if (race.is(RaceStatus.RUNNING) || race.is(RaceStatus.OFFICIAL)) {
                throw new IllegalStateException(race.getLabel() + " has already been run - the meeting cannot be cancelled.");
            }
        }
        int cancelled = 0;
        for (Race race : races) {
            if (!race.is(RaceStatus.CANCELLED)) {
                raceService.cancelInMeeting(race.getId());
                cancelled++;
            }
        }
        meeting.setStatus(MeetingStatus.CANCELLED.name());
        repository.save(meeting);
        return cancelled;
    }

    private RaceMeeting lock(Long id, Long expectedVersion) {
        RaceMeeting meeting = repository.lockById(id).orElseThrow(() -> new NotFoundException("Race meeting " + id));
        meeting.assertVersion(expectedVersion);
        return meeting;
    }

    private Specification<RaceMeeting> spec(MeetingFilter f) {
        return Specs.<RaceMeeting>all()
                .and(Specs.containsAny(f.q(), "meetingCode", "venue.name"))
                .and(Specs.equal("venue.id", f.venueId()))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("meetingDate", f.from()))
                .and(Specs.dateTo("meetingDate", f.to()));
    }
}
