package com.rollingstone.turfclub.racing.service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.integration.RegistryClient;
import com.rollingstone.turfclub.racing.integration.RegistryClient.Eligibility;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;

/**
 * The race-entry rules, used when a horse is entered, when the jockey changes and again for every runner
 * when the race is declared (things change between entry and race day: licences lapse, vets withdraw horses).
 */
@Component
public class EntryChecks {

    private final RegistryClient registry;
    private final RaceEntryRepository entryRepository;
    private final RacingSettings settings;
    private final LookupService lookups;

    public EntryChecks(RegistryClient registry, RaceEntryRepository entryRepository, RacingSettings settings,
                       LookupService lookups) {
        this.registry = registry;
        this.entryRepository = entryRepository;
        this.settings = settings;
        this.lookups = lookups;
    }

    /** Horse eligibility on race day (horse-registry-service). */
    public List<String> horseProblems(Long horseId, LocalDate day) {
        Eligibility eligibility = registry.horseEligibility(horseId, day);
        List<String> problems = new ArrayList<>();
        if (eligibility == null || !eligibility.eligible()) {
            String horse = lookups.horseLabel(horseId);
            if (eligibility == null || eligibility.reasons() == null || eligibility.reasons().isEmpty()) {
                problems.add(horse + " is not eligible on " + day);
            } else {
                eligibility.reasons().forEach(r -> problems.add(horse + ": " + r));
            }
        }
        return problems;
    }

    public List<String> licenceProblems(Long partyId, String type, LocalDate day) {
        if (partyId == null) {
            return List.of();
        }
        if (!registry.hasValidLicence(partyId, type, day)) {
            return List.of(lookups.partyLabel(partyId) + " holds no valid " + type + " licence on " + day);
        }
        return List.of();
    }

    /** The jockey may not ride twice in one race, nor in races starting closer than the configured gap. */
    public List<String> jockeyBookingProblems(Long jockeyId, Race race, Long ignoreEntryId) {
        if (jockeyId == null) {
            return List.of();
        }
        List<String> problems = new ArrayList<>();
        for (RaceEntry ride : entryRepository.findJockeyRides(jockeyId, race.getMeeting().getMeetingDate())) {
            if (Objects.equals(ride.getId(), ignoreEntryId)) {
                continue;
            }
            Race other = ride.getRace();
            String who = lookups.partyLabel(jockeyId);
            if (other.getId().equals(race.getId())) {
                problems.add(who + " already rides " + ride.getHorse().getRegisteredName() + " in this race");
            } else {
                long minutes = Math.abs(Duration.between(other.getScheduledStart(), race.getScheduledStart()).toMinutes());
                if (minutes < settings.getJockeyGapMinutes()) {
                    problems.add(who + " rides " + ride.getHorse().getRegisteredName() + " in " + other.getLabel()
                            + " at " + other.getScheduledStart().toLocalTime() + " (" + minutes + " min apart, minimum "
                            + settings.getJockeyGapMinutes() + ")");
                }
            }
        }
        return problems;
    }

    /** Everything that must hold for a runner on race day. */
    public List<String> runnerProblems(RaceEntry entry, Race race, boolean requireJockey) {
        LocalDate day = race.getMeeting().getMeetingDate();
        List<String> problems = new ArrayList<>(horseProblems(entry.getHorse().getId(), day));
        if (entry.getJockey() == null) {
            if (requireJockey) {
                problems.add(entry.getHorse().getRegisteredName() + ": no jockey named");
            }
        } else {
            problems.addAll(licenceProblems(entry.getJockey().getId(), "JOCKEY", day));
            problems.addAll(jockeyBookingProblems(entry.getJockey().getId(), race, entry.getId()));
        }
        if (entry.getTrainer() == null) {
            problems.add(entry.getHorse().getRegisteredName() + ": no trainer");
        } else {
            problems.addAll(licenceProblems(entry.getTrainer().getId(), "TRAINER", day));
        }
        return problems;
    }
}
