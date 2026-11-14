package com.rollingstone.turfclub.racing.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.racing.domain.EntryStatus;
import com.rollingstone.turfclub.racing.domain.Race;
import com.rollingstone.turfclub.racing.domain.RaceEntry;
import com.rollingstone.turfclub.racing.domain.RaceResult;
import com.rollingstone.turfclub.racing.domain.RaceStatus;
import com.rollingstone.turfclub.racing.form.ResultRowForm;
import com.rollingstone.turfclub.racing.form.ResultsForm;
import com.rollingstone.turfclub.racing.repository.RaceEntryRepository;
import com.rollingstone.turfclub.racing.repository.RaceOfficialRepository;
import com.rollingstone.turfclub.racing.repository.RaceRepository;
import com.rollingstone.turfclub.racing.repository.RaceResultRepository;

/**
 * Results. The judge records provisional results while the race is RUNNING (can be saved repeatedly);
 * the stewards certify them: positions are checked (a winner, standard competition ranking so dead heats
 * read 1, 1, 3), official_at is stamped, runners become FINISHED / DISQUALIFIED and the race OFFICIAL.
 * Official results are immutable (trg_race_result_official_*). Prize money and bet settlement read them in Stage 5.
 */
@Service
@Transactional(readOnly = true)
public class ResultService {

    public record ResultFilter(String q, LocalDate from, LocalDate to, Boolean officialOnly) {
    }

    private final RaceResultRepository repository;
    private final RaceEntryRepository entryRepository;
    private final RaceRepository raceRepository;
    private final RaceOfficialRepository officialRepository;
    private final RaceService raceService;

    public ResultService(RaceResultRepository repository, RaceEntryRepository entryRepository, RaceRepository raceRepository,
                         RaceOfficialRepository officialRepository, RaceService raceService) {
        this.repository = repository;
        this.entryRepository = entryRepository;
        this.raceRepository = raceRepository;
        this.officialRepository = officialRepository;
        this.raceService = raceService;
    }

    public List<RaceResult> ofRace(Long raceId) {
        return repository.findByRace(raceId);
    }

    public Page<RaceResult> search(ResultFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<RaceResult> export(ResultFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    /** Entry form: one row per runner that started, pre-filled with saved results. */
    public ResultsForm form(Race race) {
        Map<Long, RaceResult> saved = new HashMap<>();
        for (RaceResult r : repository.findByRace(race.getId())) {
            saved.put(r.getEntry().getId(), r);
        }
        ResultsForm form = new ResultsForm();
        form.setRaceVersionNo(race.getVersionNo());
        for (RaceEntry entry : entryRepository.findByRace(race.getId())) {
            if (!isRunner(entry)) {
                continue;
            }
            ResultRowForm row = new ResultRowForm();
            row.setEntryId(entry.getId());
            row.setHorse(entry.getHorse().getRegisteredName());
            row.setSaddlecloth(entry.getSaddleclothNo() == null ? null : entry.getSaddleclothNo().intValue());
            RaceResult r = saved.get(entry.getId());
            if (r != null) {
                row.setFinishPosition(r.getFinishPosition() == null ? null : r.getFinishPosition().intValue());
                row.setFinishTime(r.getFinishTimeText());
                row.setDisqualified(Boolean.TRUE.equals(r.getDisqualified()));
                row.setStewardNotes(r.getStewardNotes());
            }
            form.getRows().add(row);
        }
        return form;
    }

    @Transactional
    public int saveProvisional(Long raceId, ResultsForm form) {
        Race race = raceService.lock(raceId, form.getRaceVersionNo());
        if (!race.is(RaceStatus.RUNNING)) {
            throw new IllegalStateException("Results can only be recorded for a RUNNING race.");
        }
        Map<Long, RaceResult> saved = new HashMap<>();
        for (RaceResult r : repository.findByRace(raceId)) {
            saved.put(r.getEntry().getId(), r);
        }
        Map<Long, RaceEntry> runners = new HashMap<>();
        for (RaceEntry e : entryRepository.findByRace(raceId)) {
            if (isRunner(e)) {
                runners.put(e.getId(), e);
            }
        }
        int count = 0;
        for (ResultRowForm row : form.getRows()) {
            RaceEntry entry = runners.get(row.getEntryId());
            if (entry == null) {
                throw new IllegalArgumentException("Runner " + row.getEntryId() + " is not in this race.");
            }
            RaceResult result = saved.get(entry.getId());
            if (result == null) {
                result = new RaceResult();
                result.setEntry(entry);
            }
            result.setFinishPosition(row.getFinishPosition() == null ? null : row.getFinishPosition().shortValue());
            result.setFinishTimeMs(row.finishTimeMs());
            result.setDisqualified(row.isDisqualified());
            result.setStewardNotes(row.getStewardNotes() == null || row.getStewardNotes().isBlank() ? null : row.getStewardNotes().trim());
            repository.save(result);
            count++;
        }
        return count;
    }

    /** The stewards certify the result: validated, stamped official, runners and race closed. */
    @Transactional
    public Race certify(Long raceId, Long expectedVersion) {
        Race race = raceService.lock(raceId, expectedVersion);
        if (!race.is(RaceStatus.RUNNING)) {
            throw new IllegalStateException("Only a RUNNING race with recorded results can be certified.");
        }
        if (officialRepository.countRole(raceId, RaceService.ROLE_STEWARD) == 0) {
            throw new IllegalStateException("A STEWARD must be assigned to certify the result.");
        }
        Map<Long, RaceResult> results = new HashMap<>();
        for (RaceResult r : repository.findByRace(raceId)) {
            results.put(r.getEntry().getId(), r);
        }
        List<RaceEntry> runners = entryRepository.findByRace(raceId).stream().filter(ResultService::isRunner).toList();
        List<Integer> placed = new ArrayList<>();
        for (RaceEntry runner : runners) {
            RaceResult r = results.get(runner.getId());
            if (r == null) {
                throw new IllegalStateException("No result recorded for " + runner.getHorse().getRegisteredName() + ".");
            }
            if (!Boolean.TRUE.equals(r.getDisqualified()) && r.getFinishPosition() != null) {
                placed.add(r.getFinishPosition().intValue());
            }
        }
        validatePositions(placed);

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).withNano(0);
        for (RaceEntry runner : runners) {
            RaceResult r = results.get(runner.getId());
            r.setOfficialAt(now);
            if (Boolean.TRUE.equals(r.getDisqualified())) {
                r.setFinishPosition(null);
                runner.setStatus(EntryStatus.DISQUALIFIED.name());
            } else {
                runner.setStatus(EntryStatus.FINISHED.name());
            }
            repository.save(r);
            entryRepository.save(runner);
        }
        race.setStatus(RaceStatus.OFFICIAL.name());
        return raceRepository.save(race);
    }

    /** Positions of the non-disqualified finishers must read like 1, 2, 3 ... with dead heats as 1, 1, 3. */
    static void validatePositions(List<Integer> placed) {
        if (placed.isEmpty()) {
            throw new IllegalStateException("Record at least the winner's position.");
        }
        List<Integer> sorted = new ArrayList<>(placed);
        sorted.sort(Integer::compareTo);
        if (sorted.get(0) != 1) {
            throw new IllegalStateException("No winner - the best finishing position must be 1.");
        }
        for (int i = 1; i < sorted.size(); i++) {
            int position = sorted.get(i);
            if (position != sorted.get(i - 1) && position != i + 1) {
                throw new IllegalStateException("Finishing positions " + sorted + " have a gap - after "
                        + sorted.get(i - 1) + " the next position must be " + (i + 1) + " (dead heats share a position).");
            }
        }
    }

    static boolean isRunner(RaceEntry entry) {
        String s = entry.getStatus();
        return EntryStatus.STARTED.name().equals(s) || EntryStatus.FINISHED.name().equals(s)
                || EntryStatus.DISQUALIFIED.name().equals(s);
    }

    private Specification<RaceResult> spec(ResultFilter f) {
        Specification<RaceResult> spec = Specs.<RaceResult>all()
                .and(Specs.containsAny(f.q(), "entry.horse.registeredName", "entry.race.raceName", "entry.race.meeting.meetingCode"))
                .and(Specs.dateFrom("entry.race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("entry.race.meeting.meetingDate", f.to()));
        if (Boolean.TRUE.equals(f.officialOnly())) {
            spec = spec.and((root, query, cb) -> cb.isNotNull(root.get("officialAt")));
        }
        return spec;
    }
}
