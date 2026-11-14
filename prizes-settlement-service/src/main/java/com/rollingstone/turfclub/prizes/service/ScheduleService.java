package com.rollingstone.turfclub.prizes.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.prizes.domain.PrizeSchedule;
import com.rollingstone.turfclub.prizes.form.ScheduleForm;
import com.rollingstone.turfclub.prizes.repository.PrizeAwardRepository;
import com.rollingstone.turfclub.prizes.repository.PrizeScheduleRepository;
import com.rollingstone.turfclub.prizes.repository.PrizesRaceRepository;

import jakarta.persistence.EntityManager;

/**
 * Prize schedules: prize money per finishing position. Generated from the purse with PRIZE_SPLIT_n, editable
 * until prize money is awarded for the race (then fixed, trg_prize_schedule_guard_*).
 */
@Service
@Transactional(readOnly = true)
public class ScheduleService {

    public static final int FORM_LINES = 8;

    /** A race with its schedule total and award counts. */
    public record RaceRow(RaceRef race, long lines, BigDecimal scheduleTotal) {
    }

    private final PrizeScheduleRepository repository;
    private final PrizeAwardRepository awardRepository;
    private final PrizesRaceRepository raceRepository;
    private final PrizeSettings settings;
    private final EntityManager entityManager;

    public ScheduleService(PrizeScheduleRepository repository, PrizeAwardRepository awardRepository,
                           PrizesRaceRepository raceRepository, PrizeSettings settings, EntityManager entityManager) {
        this.repository = repository;
        this.awardRepository = awardRepository;
        this.raceRepository = raceRepository;
        this.settings = settings;
        this.entityManager = entityManager;
    }

    public RaceRef race(Long raceId) {
        return raceRepository.findRace(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
    }

    public List<PrizeSchedule> ofRace(Long raceId) {
        return repository.findByRace(raceId);
    }

    public BigDecimal total(Long raceId) {
        return repository.totalOfRace(raceId);
    }

    public List<RaceRow> races(LocalDate from, LocalDate to) {
        List<RaceRef> races = raceRepository.findBetween(from, to);
        if (races.isEmpty()) {
            return List.of();
        }
        Map<Long, Object[]> totals = new HashMap<>();
        for (Object[] row : repository.totalsByRace(races.stream().map(RaceRef::getId).toList())) {
            totals.put((Long) row[0], row);
        }
        List<RaceRow> rows = new ArrayList<>();
        for (RaceRef race : races) {
            Object[] t = totals.get(race.getId());
            rows.add(new RaceRow(race, t == null ? 0L : (Long) t[1], t == null ? BigDecimal.ZERO : (BigDecimal) t[2]));
        }
        return rows;
    }

    public boolean isFixed(Long raceId) {
        return awardRepository.findByRace(raceId).stream().anyMatch(a -> !"REVERSED".equals(a.getStatus()));
    }

    public ScheduleForm form(Long raceId) {
        ScheduleForm form = new ScheduleForm();
        List<PrizeSchedule> lines = repository.findByRace(raceId);
        if (!lines.isEmpty()) {
            form.setCurrency(lines.get(0).getCurrency());
        }
        Map<Integer, BigDecimal> amounts = new HashMap<>();
        int max = 0;
        for (PrizeSchedule s : lines) {
            amounts.put(s.getFinishPosition().intValue(), s.getPrizeAmount());
            max = Math.max(max, s.getFinishPosition());
        }
        for (int position = 1; position <= Math.max(FORM_LINES, max); position++) {
            form.getLines().add(new ScheduleForm.Line(position, amounts.get(position)));
        }
        return form;
    }

    /** Saves the schedule: lines with an amount are inserted / updated, blank lines removed. Returns the total. */
    @Transactional
    public BigDecimal save(Long raceId, ScheduleForm form) {
        RaceRef race = editableRace(raceId);
        String currency = form.getCurrency() == null || form.getCurrency().isBlank() ? "USD" : form.getCurrency().trim().toUpperCase();
        Map<Integer, BigDecimal> wanted = new HashMap<>();
        Set<Integer> seen = new HashSet<>();
        for (ScheduleForm.Line line : form.getLines()) {
            if (line.getPosition() == null) {
                continue;
            }
            if (!seen.add(line.getPosition())) {
                throw new IllegalArgumentException("Position " + line.getPosition() + " appears twice.");
            }
            if (line.getPosition() < 1) {
                throw new IllegalArgumentException("Positions start at 1.");
            }
            if (line.getAmount() != null) {
                if (line.getAmount().signum() < 0) {
                    throw new IllegalArgumentException("Prize money cannot be negative (position " + line.getPosition() + ").");
                }
                if (line.getAmount().stripTrailingZeros().scale() > 2) {
                    throw new IllegalArgumentException("Whole cents only (position " + line.getPosition() + ").");
                }
                wanted.put(line.getPosition(), line.getAmount().setScale(2));
            }
        }
        return apply(race, wanted, currency);
    }

    /** Replaces the schedule with the PRIZE_SPLIT_n percentages of the purse. */
    @Transactional
    public BigDecimal generate(Long raceId) {
        RaceRef race = editableRace(raceId);
        Long entityId = race.getMeeting().getVenue().getEntityId();
        List<BigDecimal> splits = settings.splits(entityId);
        if (splits.isEmpty()) {
            throw new IllegalStateException("No PRIZE_SPLIT_1.. settings - add them under Admin > Fees.");
        }
        if (race.getPurseAmount() == null || race.getPurseAmount().signum() <= 0) {
            throw new IllegalStateException(race.getLabel() + " has no purse.");
        }
        Map<Integer, BigDecimal> wanted = new HashMap<>();
        BigDecimal splitTotal = splits.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        // splits adding up to 100 % share the whole purse (rounding cents to 1st); otherwise each is a percent of the purse
        List<BigDecimal> amounts = splitTotal.compareTo(new BigDecimal("100")) == 0
                ? PrizeCalculator.split(race.getPurseAmount(), splits)
                : splits.stream().map(pct -> PrizeCalculator.percent(race.getPurseAmount(), pct)).toList();
        for (int i = 0; i < amounts.size(); i++) {
            wanted.put(i + 1, amounts.get(i));
        }
        return apply(race, wanted, "USD");
    }

    private BigDecimal apply(RaceRef race, Map<Integer, BigDecimal> wanted, String currency) {
        List<PrizeSchedule> existing = repository.findByRace(race.getId());
        boolean deleted = false;
        for (PrizeSchedule s : existing) {
            BigDecimal amount = wanted.remove(s.getFinishPosition().intValue());
            if (amount == null) {
                repository.delete(s);
                deleted = true;
            } else {
                s.setPrizeAmount(amount);
                s.setCurrency(currency);
                repository.save(s);
            }
        }
        if (deleted) {
            entityManager.flush(); // Hibernate inserts before deletes - remove old lines first
        }
        for (Map.Entry<Integer, BigDecimal> e : wanted.entrySet()) {
            PrizeSchedule s = new PrizeSchedule();
            s.setRace(race);
            s.setFinishPosition(e.getKey().shortValue());
            s.setPrizeAmount(e.getValue());
            s.setCurrency(currency);
            repository.save(s);
        }
        entityManager.flush();
        return repository.totalOfRace(race.getId());
    }

    private RaceRef editableRace(Long raceId) {
        RaceRef race = race(raceId);
        if (race.isCancelled()) {
            throw new IllegalStateException(race.getLabel() + " is cancelled.");
        }
        if (isFixed(raceId)) {
            throw new IllegalStateException("Prize money has been awarded for " + race.getLabel() + " - the schedule is fixed.");
        }
        return race;
    }
}
