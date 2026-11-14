package com.rollingstone.turfclub.racing.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.racing.domain.EntryStatus;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.domain.RaceMeeting;
import com.rollingstone.turfclub.racing.domain.RaceOfficial;
import com.rollingstone.turfclub.racing.domain.RaceStatus;
import com.rollingstone.turfclub.racing.domain.Surface;
import com.rollingstone.turfclub.racing.form.OfficialForm;
import com.rollingstone.turfclub.racing.form.RaceForm;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;
import com.rollingstone.turfclub.racing.repository.RaceMeetingRepository;
import com.rollingstone.turfclub.racing.repository.RaceOfficialRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;

import jakarta.persistence.EntityManager;

/**
 * Races of a meeting and their lifecycle (see {@link RaceStatus}).
 * <ul>
 *   <li>declare - every runner re-checked (horse eligible, licences valid, jockey not double-booked), barrier
 *       draw, entries DECLARED, PURSE_COMMITMENT to the GL (Dr purse expense / Cr prize money payable)</li>
 *   <li>start - needs a STEWARD; runners STARTED</li>
 *   <li>cancel - runners SCRATCHED; a declared purse is released (PURSE_RELEASE)</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class RaceService {

    public static final String EVENT_PURSE_COMMITMENT = "PURSE_COMMITMENT";
    public static final String EVENT_PURSE_RELEASE = "PURSE_RELEASE";
    public static final String ROLE_STEWARD = "STEWARD";

    private static final SecureRandom RANDOM = new SecureRandom();

    public record DeclareResult(Race race, int runners, String purseMessage) {
    }

    private final RaceRepository repository;
    private final RaceMeetingRepository meetingRepository;
    private final RaceEntryRepository entryRepository;
    private final RaceOfficialRepository officialRepository;
    private final EntryChecks checks;
    private final RacingSettings settings;
    private final RefDataService ref;
    private final LookupService lookups;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public RaceService(RaceRepository repository, RaceMeetingRepository meetingRepository, RaceEntryRepository entryRepository,
                       RaceOfficialRepository officialRepository, EntryChecks checks, RacingSettings settings,
                       RefDataService ref, LookupService lookups, AccountingEventPublisher publisher,
                       EntityManager entityManager) {
        this.repository = repository;
        this.meetingRepository = meetingRepository;
        this.entryRepository = entryRepository;
        this.officialRepository = officialRepository;
        this.checks = checks;
        this.settings = settings;
        this.ref = ref;
        this.lookups = lookups;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    // ------------------------------------------------------------------ queries

    public Race get(Long id) {
        return repository.findWithMeeting(id).orElseThrow(() -> new NotFoundException("Race " + id));
    }

    public List<Race> ofMeeting(Long meetingId) {
        return repository.findByMeeting(meetingId);
    }

    public List<RaceEntry> runners(Long raceId) {
        return entryRepository.findByRace(raceId);
    }

    public List<RaceOfficial> officials(Long raceId) {
        return officialRepository.findByRace(raceId);
    }

    // ------------------------------------------------------------------ maintenance

    @Transactional
    public Race save(Long meetingId, RaceForm form) {
        RaceMeeting meeting = meetingRepository.lockById(meetingId).orElseThrow(() -> new NotFoundException("Race meeting " + meetingId));
        if (!meeting.isEditable()) {
            throw new IllegalStateException("Races of a " + meeting.getStatus() + " meeting cannot be changed.");
        }
        Race race;
        if (form.getId() == null) {
            race = new Race();
            race.setMeeting(meeting);
            race.setRaceNo((short) (repository.maxRaceNo(meetingId) + 1));
        } else {
            race = get(form.getId());
            if (!race.getMeeting().getId().equals(meetingId)) {
                throw new NotFoundException("Race " + form.getId());
            }
            race.assertVersion(form.getVersionNo());
            if (!race.is(RaceStatus.SCHEDULED)) {
                throw new IllegalStateException("A " + race.getStatus() + " race can no longer be changed.");
            }
        }
        String surface = form.getSurface().toUpperCase(Locale.ROOT);
        try {
            Surface.valueOf(surface);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown surface " + form.getSurface());
        }
        LocalDateTime start = meeting.getMeetingDate().atTime(form.getStartTime());
        if (repository.countSameStart(meetingId, start, race.getId()) > 0) {
            throw new IllegalArgumentException("Another race of this meeting starts at " + form.getStartTime() + ".");
        }
        race.setRaceName(form.getRaceName().trim());
        race.setScheduledStart(start);
        race.setDistanceM(form.getDistanceM());
        race.setSurface(surface);
        race.setPurseAmount(form.getPurseAmount());
        return repository.save(race);
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public DeclareResult declare(Long raceId, Long expectedVersion) {
        Race race = lock(raceId, expectedVersion);
        if (!race.is(RaceStatus.SCHEDULED)) {
            throw new IllegalStateException("Only a SCHEDULED race can be declared.");
        }
        if (!"OPEN".equals(race.getMeeting().getStatus())) {
            throw new IllegalStateException("Publish the race card (open the meeting) before declaring races.");
        }
        List<RaceEntry> field = new ArrayList<>(entryRepository.findByRace(raceId).stream().filter(RaceEntry::isLive).toList());
        if (field.size() < settings.getMinRunners()) {
            throw new IllegalStateException("A race needs at least " + settings.getMinRunners() + " runners - it has " + field.size() + ".");
        }
        List<String> problems = new ArrayList<>();
        for (RaceEntry entry : field) {
            problems.addAll(checks.runnerProblems(entry, race, true));
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("The field cannot be declared: " + String.join("; ", problems)
                    + ". Fix or scratch these runners first.");
        }
        // barrier draw: a random permutation of 1..n
        List<Short> draws = new ArrayList<>();
        for (short i = 1; i <= field.size(); i++) {
            draws.add(i);
        }
        Collections.shuffle(draws, RANDOM);
        for (int i = 0; i < field.size(); i++) {
            RaceEntry entry = field.get(i);
            entry.setDrawNo(draws.get(i));
            entry.setStatus(EntryStatus.DECLARED.name());
        }
        entryRepository.saveAll(field);
        race.setStatus(RaceStatus.DECLARED.name());
        repository.save(race);

        String purseMessage = null;
        if (race.getPurseAmount().signum() > 0) {
            purseMessage = publishPurse(race, EVENT_PURSE_COMMITMENT, "PURSE-" + race.getId(), "Purse committed " + race.getLabel());
        }
        return new DeclareResult(race, field.size(), purseMessage);
    }

    @Transactional
    public Race start(Long raceId, Long expectedVersion) {
        Race race = lock(raceId, expectedVersion);
        if (!race.is(RaceStatus.DECLARED)) {
            throw new IllegalStateException("Only a DECLARED race can be started.");
        }
        if (officialRepository.countRole(raceId, ROLE_STEWARD) == 0) {
            throw new IllegalStateException("Assign at least one STEWARD before the race starts.");
        }
        List<RaceEntry> runners = entryRepository.findByRace(raceId).stream()
                .filter(e -> EntryStatus.DECLARED.name().equals(e.getStatus())).toList();
        for (RaceEntry entry : runners) {
            entry.setStatus(EntryStatus.STARTED.name());
        }
        entryRepository.saveAll(runners);
        race.setStatus(RaceStatus.RUNNING.name());
        return repository.save(race);
    }

    @Transactional
    public Race cancel(Long raceId, Long expectedVersion) {
        Race race = lock(raceId, expectedVersion);
        doCancel(race);
        return race;
    }

    /** Used by MeetingService.cancel inside its transaction. */
    @Transactional
    public void cancelInMeeting(Long raceId) {
        Race race = repository.lockById(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        doCancel(race);
    }

    private void doCancel(Race race) {
        if (!race.is(RaceStatus.SCHEDULED) && !race.is(RaceStatus.DECLARED)) {
            throw new IllegalStateException("A " + race.getStatus() + " race cannot be cancelled.");
        }
        boolean wasDeclared = race.is(RaceStatus.DECLARED);
        List<RaceEntry> live = entryRepository.findByRace(race.getId()).stream().filter(RaceEntry::isLive).toList();
        for (RaceEntry entry : live) {
            entry.setStatus(EntryStatus.SCRATCHED.name());
        }
        entryRepository.saveAll(live);
        race.setStatus(RaceStatus.CANCELLED.name());
        repository.save(race);
        if (wasDeclared && race.getPurseAmount().signum() > 0) {
            publishPurse(race, EVENT_PURSE_RELEASE, "PURSE-REL-" + race.getId(), "Purse released " + race.getLabel() + " (cancelled)");
        }
    }

    private String publishPurse(Race race, String eventCode, String reference, String description) {
        Long entityId = race.getMeeting().getVenue().getEntityId();
        LegalEntityRef entity = lookups.legalEntity(entityId);
        String currency = entity == null ? "USD" : entity.getBaseCurrency();
        BigDecimal amount = race.getPurseAmount();
        publisher.publish(entityId, eventCode, reference, settings.venueNow(race.getMeeting().getVenue()).toLocalDate(),
                currency, amount, null, description);
        return eventCode + " " + amount.toPlainString() + " " + currency + " sent to the GL (" + reference + ")";
    }

    // ------------------------------------------------------------------ officials

    @Transactional
    public RaceOfficial addOfficial(Long raceId, OfficialForm form) {
        Race race = get(raceId);
        if (race.is(RaceStatus.OFFICIAL) || race.is(RaceStatus.CANCELLED)) {
            throw new IllegalStateException("Officials of a " + race.getStatus() + " race cannot be changed.");
        }
        if (!ref.isValidKey("RACE_OFFICIAL_ROLE", form.getRoleCode())) {
            throw new IllegalArgumentException("Unknown role " + form.getRoleCode() + ".");
        }
        PartyRef official = entityManager.find(PartyRef.class, form.getOfficialPartyId());
        if (official == null) {
            throw new IllegalArgumentException("Official " + form.getOfficialPartyId() + " does not exist.");
        }
        if (officialRepository.countAssignment(raceId, official.getId(), form.getRoleCode()) > 0) {
            throw new IllegalArgumentException(official.getLabel() + " is already " + form.getRoleCode() + " for this race.");
        }
        List<String> problems = checks.licenceProblems(official.getId(), "OFFICIAL", race.getMeeting().getMeetingDate());
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(problems.get(0) + ".");
        }
        RaceOfficial assignment = new RaceOfficial();
        assignment.setRace(race);
        assignment.setOfficial(official);
        assignment.setRoleCode(form.getRoleCode());
        return officialRepository.save(assignment);
    }

    @Transactional
    public void removeOfficial(Long raceId, Long officialId) {
        RaceOfficial assignment = officialRepository.findById(officialId)
                .orElseThrow(() -> new NotFoundException("Official assignment " + officialId));
        if (!assignment.getRace().getId().equals(raceId)) {
            throw new NotFoundException("Official assignment " + officialId);
        }
        Race race = get(raceId);
        if (race.is(RaceStatus.OFFICIAL) || race.is(RaceStatus.CANCELLED)) {
            throw new IllegalStateException("Officials of a " + race.getStatus() + " race cannot be changed.");
        }
        if (race.is(RaceStatus.RUNNING) && ROLE_STEWARD.equals(assignment.getRoleCode())
                && officialRepository.countRole(raceId, ROLE_STEWARD) <= 1) {
            throw new IllegalStateException("A running race must keep at least one STEWARD.");
        }
        officialRepository.delete(assignment);
    }

    Race lock(Long raceId, Long expectedVersion) {
        Race race = repository.lockById(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        race.assertVersion(expectedVersion);
        return race;
    }
}
