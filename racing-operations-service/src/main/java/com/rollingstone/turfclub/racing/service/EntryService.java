package com.rollingstone.turfclub.racing.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.HorseRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.racing.domain.EntryStatus;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.domain.RaceStatus;
import com.rollingstone.turfclub.racing.form.EntryForm;
import com.rollingstone.turfclub.racing.integration.RegistryClient;
import com.rollingstone.turfclub.racing.integration.RegistryClient.OwnerShare;
import com.rollingstone.turfclub.racing.integration.RegistryClient.TrainerInfo;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;

import jakarta.persistence.EntityManager;

/**
 * Race entries. Entering a horse (race SCHEDULED, race row locked):
 * horse eligible on race day, trainer = the horse's trainer on race day unless named and licensed, jockey
 * (optional until declaration) licensed and not double-booked, field not full, horse not already entered
 * that day (trg_race_entry_one_run_*). The next saddlecloth number is assigned and RACE_ENTRY_FEE
 * (fee RACING / ENTRY_FEE) is charged to the horse's main owner, reference ENT-&lt;id&gt;.
 * Scratching is refused after the cut-off (turfclub.racing.scratch-cutoff-minutes before the start,
 * venue time); entry fees are not refunded.
 */
@Service
@Transactional(readOnly = true)
public class EntryService {

    public static final String EVENT_ENTRY_FEE = "RACE_ENTRY_FEE";
    public static final String FEE_ENTRY = "ENTRY_FEE";

    public record EntryResult(RaceEntry entry, String feeMessage) {
    }

    /** Outcome of the entry rules without saving anything (also served by GET /api/v1/races/{id}/entry-check). */
    public record PreCheck(boolean ok, PartyRef trainer, PartyRef jockey, List<String> problems) {
    }

    private final RaceEntryRepository repository;
    private final RaceRepository raceRepository;
    private final EntryChecks checks;
    private final RegistryClient registry;
    private final RacingSettings settings;
    private final FeeService fees;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public EntryService(RaceEntryRepository repository, RaceRepository raceRepository, EntryChecks checks,
                        RegistryClient registry, RacingSettings settings, FeeService fees,
                        AccountingEventPublisher publisher, EntityManager entityManager) {
        this.repository = repository;
        this.raceRepository = raceRepository;
        this.checks = checks;
        this.registry = registry;
        this.settings = settings;
        this.fees = fees;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public RaceEntry get(Long raceId, Long entryId) {
        RaceEntry entry = repository.findWithRelations(entryId).orElseThrow(() -> new NotFoundException("Entry " + entryId));
        if (!entry.getRace().getId().equals(raceId)) {
            throw new NotFoundException("Entry " + entryId);
        }
        return entry;
    }

    /** Scratch deadline of a race (venue local time). */
    public LocalDateTime scratchDeadline(Race race) {
        return race.getScheduledStart().minusMinutes(settings.getScratchCutoffMinutes());
    }

    @Transactional
    public EntryResult enter(Long raceId, EntryForm form) {
        Race race = raceRepository.lockById(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        if (!race.is(RaceStatus.SCHEDULED)) {
            throw new IllegalStateException("Entries are closed - the race is " + race.getStatus() + ".");
        }
        if (!race.getMeeting().isEditable()) {
            throw new IllegalStateException("The meeting is " + race.getMeeting().getStatus() + ".");
        }
        if (repository.countLive(raceId) >= settings.getMaxRunners()) {
            throw new IllegalStateException("The field is full (" + settings.getMaxRunners() + " runners).");
        }
        HorseRef horse = entityManager.find(HorseRef.class, form.getHorseId());
        if (horse == null) {
            throw new IllegalArgumentException("Horse " + form.getHorseId() + " does not exist.");
        }
        if (repository.countLiveForHorse(raceId, horse.getId()) > 0) {
            throw new IllegalArgumentException(horse.getLabel() + " is already entered in this race.");
        }
        PreCheck check = runChecks(race, horse, form.getJockeyPartyId(), form.getTrainerPartyId());
        if (!check.problems().isEmpty()) {
            throw new IllegalArgumentException("Entry refused: " + String.join("; ", check.problems()) + ".");
        }
        LocalDate day = race.getMeeting().getMeetingDate();
        PartyRef trainer = check.trainer();
        PartyRef jockey = check.jockey();

        RaceEntry entry = new RaceEntry();
        entry.setRace(race);
        entry.setHorse(horse);
        entry.setTrainer(trainer);
        entry.setJockey(jockey);
        entry.setCarriedWeightKg(form.getCarriedWeightKg());
        entry.setSaddleclothNo((short) (repository.maxSaddlecloth(raceId) + 1));
        RaceEntry saved = repository.saveAndFlush(entry);
        return new EntryResult(saved, chargeEntryFee(saved, race, day));
    }

    /** Read-only: would this horse / jockey / trainer be accepted in the race? */
    public PreCheck preCheck(Long raceId, Long horseId, Long jockeyId, Long trainerId) {
        Race race = raceRepository.findWithMeeting(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        HorseRef horse = entityManager.find(HorseRef.class, horseId);
        if (horse == null) {
            throw new NotFoundException("Horse " + horseId);
        }
        PreCheck check = runChecks(race, horse, jockeyId, trainerId);
        List<String> problems = new ArrayList<>(check.problems());
        if (!race.is(RaceStatus.SCHEDULED)) {
            problems.add(0, "Entries are closed - the race is " + race.getStatus());
        }
        if (repository.countLiveForHorse(raceId, horseId) > 0) {
            problems.add(0, horse.getLabel() + " is already entered in this race");
        }
        return new PreCheck(problems.isEmpty(), check.trainer(), check.jockey(), problems);
    }

    private PreCheck runChecks(Race race, HorseRef horse, Long jockeyId, Long trainerId) {
        LocalDate day = race.getMeeting().getMeetingDate();
        List<String> problems = new ArrayList<>(checks.horseProblems(horse.getId(), day));
        for (RaceEntry run : repository.findHorseRuns(horse.getId(), day)) {
            if (!run.getRace().getId().equals(race.getId())) {
                problems.add(horse.getRegisteredName() + " already runs in " + run.getRace().getLabel() + " on " + day
                        + " (one run per race day)");
            }
        }
        PartyRef trainer = resolveTrainer(trainerId, horse, day, problems);
        if (trainer != null) {
            problems.addAll(checks.licenceProblems(trainer.getId(), "TRAINER", day));
        }
        PartyRef jockey = null;
        if (jockeyId != null) {
            jockey = party(jockeyId, "Jockey");
            problems.addAll(checks.licenceProblems(jockey.getId(), "JOCKEY", day));
            problems.addAll(checks.jockeyBookingProblems(jockey.getId(), race, null));
        }
        return new PreCheck(problems.isEmpty(), trainer, jockey, problems);
    }

    private PartyRef resolveTrainer(Long trainerId, HorseRef horse, LocalDate day, List<String> problems) {
        if (trainerId != null) {
            return party(trainerId, "Trainer");
        }
        TrainerInfo current = registry.trainer(horse.getId(), day);
        if (current == null || current.trainerPartyId() == null) {
            problems.add(horse.getLabel() + " has no trainer on " + day + " (assign one in Participants, or name the trainer)");
            return null;
        }
        return party(current.trainerPartyId(), "Trainer");
    }

    private String chargeEntryFee(RaceEntry entry, Race race, LocalDate day) {
        Long entityId = race.getMeeting().getVenue().getEntityId();
        FeeSchedule fee = fees.activeFee(entityId, FEE_ENTRY).orElse(null);
        if (fee == null || fee.getAmount().signum() <= 0) {
            return "No active RACING / " + FEE_ENTRY + " fee - no entry fee charged.";
        }
        List<OwnerShare> owners = registry.owners(entry.getHorse().getId(), day);
        Long mainOwner = owners.isEmpty() ? null : owners.get(0).partyId();
        publisher.publish(entityId, EVENT_ENTRY_FEE, entry.getReference(), settings.venueNow(race.getMeeting().getVenue()).toLocalDate(),
                fee.getCurrency(), fee.getAmount(), mainOwner,
                "Entry fee " + entry.getHorse().getRegisteredName() + " - " + race.getLabel() + " " + day);
        return "Entry fee " + fee.getAmount().toPlainString() + " " + fee.getCurrency() + " charged to "
                + (owners.isEmpty() ? "the owner" : owners.get(0).owner()) + " (" + entry.getReference() + ").";
    }

    /** Names or changes the jockey and weight while the runner is ENTERED or DECLARED. */
    @Transactional
    public RaceEntry changeRider(Long raceId, Long entryId, Long jockeyId, java.math.BigDecimal weight, Long expectedVersion) {
        Race race = raceRepository.lockById(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        RaceEntry entry = get(raceId, entryId);
        entry.assertVersion(expectedVersion);
        if (!EntryStatus.ENTERED.name().equals(entry.getStatus()) && !EntryStatus.DECLARED.name().equals(entry.getStatus())) {
            throw new IllegalStateException("The rider of a " + entry.getStatus() + " runner cannot be changed.");
        }
        if (weight != null && (weight.compareTo(new java.math.BigDecimal("45")) < 0 || weight.compareTo(new java.math.BigDecimal("75")) > 0)) {
            throw new IllegalArgumentException("Carried weight must be between 45 and 75 kg.");
        }
        PartyRef jockey = null;
        if (jockeyId != null) {
            jockey = party(jockeyId, "Jockey");
            List<String> problems = new ArrayList<>(checks.licenceProblems(jockeyId, "JOCKEY", race.getMeeting().getMeetingDate()));
            problems.addAll(checks.jockeyBookingProblems(jockeyId, race, entryId));
            if (!problems.isEmpty()) {
                throw new IllegalArgumentException(String.join("; ", problems) + ".");
            }
        } else if (EntryStatus.DECLARED.name().equals(entry.getStatus())) {
            throw new IllegalArgumentException("A declared runner must keep a jockey.");
        }
        entry.setJockey(jockey);
        entry.setCarriedWeightKg(weight);
        return repository.save(entry);
    }

    @Transactional
    public RaceEntry scratch(Long raceId, Long entryId, Long expectedVersion) {
        Race race = raceRepository.lockById(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        RaceEntry entry = get(raceId, entryId);
        entry.assertVersion(expectedVersion);
        if (!EntryStatus.ENTERED.name().equals(entry.getStatus()) && !EntryStatus.DECLARED.name().equals(entry.getStatus())) {
            throw new IllegalStateException("A " + entry.getStatus() + " runner cannot be scratched.");
        }
        LocalDateTime deadline = scratchDeadline(race);
        if (settings.venueNow(race.getMeeting().getVenue()).isAfter(deadline)) {
            throw new IllegalStateException("The scratch deadline was " + deadline.toLocalDate() + " " + deadline.toLocalTime()
                    + " (" + settings.getScratchCutoffMinutes() + " minutes before the start).");
        }
        entry.setStatus(EntryStatus.SCRATCHED.name());
        entry.setDrawNo(null);
        return repository.save(entry);
    }

    private PartyRef party(Long id, String role) {
        PartyRef party = entityManager.find(PartyRef.class, id);
        if (party == null) {
            throw new IllegalArgumentException(role + " " + id + " does not exist.");
        }
        return party;
    }
}
