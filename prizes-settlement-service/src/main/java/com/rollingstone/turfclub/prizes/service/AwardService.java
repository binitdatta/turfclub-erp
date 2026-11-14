package com.rollingstone.turfclub.prizes.service;

import java.math.BigDecimal;
import java.time.LocalDate;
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

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.lookup.RaceResultRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.prizes.domain.AwardStatus;
import com.rollingstone.turfclub.prizes.domain.AwardType;
import com.rollingstone.turfclub.prizes.domain.PrizeAward;
import com.rollingstone.turfclub.prizes.domain.PrizeSchedule;
import com.rollingstone.turfclub.prizes.integration.SettlementClients;
import com.rollingstone.turfclub.prizes.integration.SettlementClients.OwnerShare;
import com.rollingstone.turfclub.prizes.repository.PrizeAwardRepository;
import com.rollingstone.turfclub.prizes.repository.PrizeScheduleRepository;
import com.rollingstone.turfclub.prizes.repository.PrizesRaceRepository;

import jakarta.persistence.EntityManager;

/**
 * Prize money awards from the certified result.
 * <ol>
 *   <li>Calculate (race OFFICIAL in race operations): prize per placed horse from the prize schedule (dead heats share
 *       the positions they cover); the jockey gets JOCKEY_SHARE_PCT, the trainer TRAINER_SHARE_PCT, the owners in force
 *       on race day (horse registry) the rest by ownership share; PRIZE_WITHHOLDING_PCT is withheld. Recalculating
 *       replaces CALCULATED awards.</li>
 *   <li>Approve (whole race): awards become APPROVED. The purse was expensed when the race was declared
 *       (RACING / PURSE_COMMITMENT), so only the difference is posted: PRIZE_AWARD (awarded more than the purse) or
 *       PRIZE_UNAWARDED (less, e.g. a short field), plus TAX_WITHHELD for the withholding.</li>
 *   <li>Pay: PRIZE_PAYMENT for the net amount (Dr prize money payable / Cr bank).</li>
 * </ol>
 */
@Service
@Transactional(readOnly = true)
public class AwardService {

    public record AwardFilter(String q, String awardType, String status, LocalDate from, LocalDate to) {
    }

    /** Race-level totals of the awards. */
    public record RaceTotals(BigDecimal gross, BigDecimal withholding, BigDecimal net, long calculated, long approved, long paid) {
    }

    private final PrizeAwardRepository repository;
    private final PrizeScheduleRepository scheduleRepository;
    private final PrizesRaceRepository raceRepository;
    private final SettlementClients clients;
    private final PrizeSettings settings;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public AwardService(PrizeAwardRepository repository, PrizeScheduleRepository scheduleRepository,
                        PrizesRaceRepository raceRepository, SettlementClients clients, PrizeSettings settings,
                        AccountingEventPublisher publisher, EntityManager entityManager) {
        this.repository = repository;
        this.scheduleRepository = scheduleRepository;
        this.raceRepository = raceRepository;
        this.clients = clients;
        this.settings = settings;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public Page<PrizeAward> search(AwardFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<PrizeAward> export(AwardFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<PrizeAward> ofRace(Long raceId) {
        return repository.findByRace(raceId);
    }

    public List<PrizeAward> ofParty(Long partyId) {
        return repository.findByBeneficiary(partyId);
    }

    public RaceTotals totals(List<PrizeAward> awards) {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal withholding = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        long calculated = 0;
        long approved = 0;
        long paid = 0;
        for (PrizeAward a : awards) {
            if (a.is(AwardStatus.REVERSED)) {
                continue;
            }
            gross = gross.add(a.getGrossAmount());
            withholding = withholding.add(a.getWithholdingAmount());
            net = net.add(a.getNetAmount());
            if (a.is(AwardStatus.CALCULATED)) {
                calculated++;
            } else if (a.is(AwardStatus.APPROVED)) {
                approved++;
            } else if (a.is(AwardStatus.PAID)) {
                paid++;
            }
        }
        return new RaceTotals(gross, withholding, net, calculated, approved, paid);
    }

    /** (Re)calculates the awards of an official race; returns the number of award lines. */
    @Transactional
    public int calculate(Long raceId) {
        RaceRef race = raceRepository.findRace(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        List<PrizeAward> existing = repository.findByRace(raceId);
        if (existing.stream().anyMatch(a -> a.is(AwardStatus.APPROVED) || a.is(AwardStatus.PAID))) {
            throw new IllegalStateException("Prize money of " + race.getLabel() + " is already approved - it can no longer be recalculated.");
        }
        SettlementClients.Race certified = clients.race(raceId);
        if (certified == null || !certified.isOfficial()) {
            throw new IllegalStateException(race.getLabel() + " is " + (certified == null ? "unknown" : certified.status())
                    + " in race operations - prize money is awarded on the certified (OFFICIAL) result only.");
        }
        List<PrizeSchedule> schedule = scheduleRepository.findByRace(raceId);
        if (schedule.isEmpty()) {
            throw new IllegalStateException("No prize schedule for " + race.getLabel() + " - generate it from the purse first.");
        }
        for (PrizeAward a : existing) {
            repository.delete(a);
        }
        entityManager.flush(); // old CALCULATED lines go before the new ones are inserted

        Map<Integer, BigDecimal> amounts = new HashMap<>();
        String currency = schedule.get(0).getCurrency();
        for (PrizeSchedule s : schedule) {
            amounts.put(s.getFinishPosition().intValue(), s.getPrizeAmount());
        }
        List<PrizeCalculator.Placed> placed = new ArrayList<>();
        for (SettlementClients.Result r : certified.results()) {
            if (!r.disqualified() && r.position() != null && r.officialAt() != null) {
                placed.add(new PrizeCalculator.Placed(r.entryId(), r.position()));
            }
        }
        Map<Long, BigDecimal> prizes = PrizeCalculator.horsePrizes(amounts, placed);
        Map<Long, SettlementClients.Runner> runners = new HashMap<>();
        for (SettlementClients.Runner r : certified.runners()) {
            runners.put(r.entryId(), r);
        }

        Long entityId = race.getMeeting().getVenue().getEntityId();
        BigDecimal jockeyPct = settings.jockeyPct(entityId);
        BigDecimal trainerPct = settings.trainerPct(entityId);
        BigDecimal withholdingPct = settings.prizeWithholdingPct(entityId);
        LocalDate raceDay = race.getMeeting().getMeetingDate();
        int lines = 0;
        for (Map.Entry<Long, BigDecimal> e : prizes.entrySet()) {
            SettlementClients.Runner runner = runners.get(e.getKey());
            RaceResultRef result = raceRepository.findOfficialResult(e.getKey()).orElseThrow(() ->
                    new IllegalStateException("No certified result row for runner " + e.getKey() + "."));
            BigDecimal prize = e.getValue();
            BigDecimal ownersPart = prize;
            if (runner != null && runner.jockeyPartyId() != null && jockeyPct.signum() > 0) {
                BigDecimal jockey = PrizeCalculator.percent(prize, jockeyPct);
                lines += award(result, runner.jockeyPartyId(), AwardType.JOCKEY, jockey, withholdingPct, currency);
                ownersPart = ownersPart.subtract(jockey);
            }
            if (runner != null && runner.trainerPartyId() != null && trainerPct.signum() > 0) {
                BigDecimal trainer = PrizeCalculator.percent(prize, trainerPct);
                lines += award(result, runner.trainerPartyId(), AwardType.TRAINER, trainer, withholdingPct, currency);
                ownersPart = ownersPart.subtract(trainer);
            }
            Long horseId = runner == null ? null : runner.horseId();
            List<OwnerShare> owners = horseId == null ? List.of() : clients.owners(horseId, raceDay);
            List<OwnerShare> withShare = owners.stream()
                    .filter(o -> o.ownershipPct() != null && o.ownershipPct().signum() > 0).toList();
            if (withShare.isEmpty()) {
                throw new IllegalStateException((runner == null ? "Runner " + e.getKey() : runner.horse())
                        + " has no owner in force on " + raceDay + " (Horse Registry > ownership) - prize money cannot be split.");
            }
            List<BigDecimal> shares = PrizeCalculator.split(ownersPart, withShare.stream().map(OwnerShare::ownershipPct).toList());
            for (int i = 0; i < withShare.size(); i++) {
                lines += award(result, withShare.get(i).partyId(), AwardType.OWNER, shares.get(i), withholdingPct, currency);
            }
        }
        return lines;
    }

    private int award(RaceResultRef result, Long partyId, AwardType type, BigDecimal gross, BigDecimal withholdingPct,
                      String currency) {
        if (gross.signum() <= 0) {
            return 0;
        }
        PartyRef party = entityManager.find(PartyRef.class, partyId);
        if (party == null) {
            throw new IllegalStateException("Party " + partyId + " does not exist.");
        }
        BigDecimal withholding = PrizeCalculator.percent(gross, withholdingPct);
        PrizeAward award = new PrizeAward();
        award.setResult(result);
        award.setBeneficiary(party);
        award.setAwardType(type.name());
        award.setGrossAmount(gross);
        award.setWithholdingAmount(withholding);
        award.setNetAmount(gross.subtract(withholding));
        award.setCurrency(currency);
        award.setStatus(AwardStatus.CALCULATED.name());
        repository.save(award);
        return 1;
    }

    /** Approves every CALCULATED award of the race and posts the purse difference and the withholding. */
    @Transactional
    public RaceTotals approveRace(Long raceId) {
        RaceRef race = raceRepository.findRace(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        List<PrizeAward> awards = repository.findByRace(raceId);
        List<PrizeAward> calculated = awards.stream().filter(a -> a.is(AwardStatus.CALCULATED)).toList();
        if (calculated.isEmpty()) {
            throw new IllegalStateException("Nothing to approve - calculate the prize money first.");
        }
        if (calculated.size() != awards.stream().filter(a -> !a.is(AwardStatus.REVERSED)).count()) {
            throw new IllegalStateException("Part of the prize money is already approved.");
        }
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal withholding = BigDecimal.ZERO;
        for (PrizeAward a : calculated) {
            a.setStatus(AwardStatus.APPROVED.name());
            repository.save(a);
            gross = gross.add(a.getGrossAmount());
            withholding = withholding.add(a.getWithholdingAmount());
        }
        Long entityId = race.getMeeting().getVenue().getEntityId();
        LocalDate day = race.getMeeting().getMeetingDate();
        String currency = calculated.get(0).getCurrency();
        String ref = "PRZ-R" + raceId;
        BigDecimal committed = race.getPurseAmount() == null ? BigDecimal.ZERO : race.getPurseAmount();
        BigDecimal difference = gross.subtract(committed);
        String label = race.getFullLabel();
        if (difference.signum() > 0) {
            publisher.publish(entityId, "PRIZE_AWARD", ref + "-ADJ", day, currency, difference, null,
                    "Prize money above the committed purse " + label);
        } else if (difference.signum() < 0) {
            publisher.publish(entityId, "PRIZE_UNAWARDED", ref + "-ADJ", day, currency, difference.negate(), null,
                    "Committed purse not awarded " + label);
        }
        if (withholding.signum() > 0) {
            publisher.publish(entityId, "TAX_WITHHELD", ref + "-WHT", day, currency, withholding, null,
                    "Withholding on prize money " + label);
        }
        return totals(repository.findByRace(raceId));
    }

    /** Pays one APPROVED award (PRIZE_PAYMENT, net amount). */
    @Transactional
    public PrizeAward pay(Long awardId, Long expectedVersion) {
        PrizeAward award = repository.lockById(awardId).orElseThrow(() -> new NotFoundException("Prize award " + awardId));
        award.assertVersion(expectedVersion);
        return payLocked(award);
    }

    /** Pays every APPROVED award of the race; returns how many. */
    @Transactional
    public int payRace(Long raceId) {
        int paid = 0;
        for (PrizeAward candidate : repository.findByRace(raceId)) {
            if (candidate.is(AwardStatus.APPROVED)) {
                payLocked(repository.lockById(candidate.getId()).orElseThrow());
                paid++;
            }
        }
        if (paid == 0) {
            throw new IllegalStateException("No APPROVED prize money to pay.");
        }
        return paid;
    }

    private PrizeAward payLocked(PrizeAward award) {
        if (!award.is(AwardStatus.APPROVED)) {
            throw new IllegalStateException("Only APPROVED prize money can be paid (award is " + award.getStatus() + ").");
        }
        award.setStatus(AwardStatus.PAID.name());
        repository.save(award);
        RaceRef race = award.getResult().getEntry().getRace();
        Long entityId = race.getMeeting().getVenue().getEntityId();
        if (award.getNetAmount().signum() > 0) {
            publisher.publish(entityId, "PRIZE_PAYMENT", "PRZ-A" + award.getId(), race.getMeeting().getVenue().localNow().toLocalDate(),
                    award.getCurrency(), award.getNetAmount(), award.getBeneficiary().getId(),
                    award.getAwardType() + " prize money " + award.getResult().getEntry().getHorse().getRegisteredName() + " "
                            + race.getFullLabel() + " to " + award.getBeneficiary().getDisplayName());
        }
        return award;
    }

    private Specification<PrizeAward> spec(AwardFilter f) {
        return Specs.<PrizeAward>all()
                .and(Specs.containsAny(f.q(), "beneficiary.displayName", "result.entry.horse.registeredName",
                        "result.entry.race.raceName", "result.entry.race.meeting.meetingCode"))
                .and(Specs.equal("awardType", f.awardType()))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("result.entry.race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("result.entry.race.meeting.meetingDate", f.to()));
    }
}
