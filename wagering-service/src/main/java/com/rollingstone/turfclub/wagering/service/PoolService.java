package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.RaceEntryRef;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.BettingPool;
import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.domain.TicketStatus;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.repository.BettingPoolRepository;
import com.rollingstone.turfclub.wagering.repository.WageringRaceRepository;
import com.rollingstone.turfclub.wagering.repository.WagerTicketRepository;

/**
 * Betting pools. One pool per race and bet type, opened while the race is SCHEDULED or DECLARED and its start
 * (venue time) is ahead. The auto-close job closes pools at the off (race RUNNING / OFFICIAL, or the scheduled
 * start has passed) and voids the pools of a cancelled race, refunding every ticket (WAGER_REFUND).
 */
@Service
@Transactional(readOnly = true)
public class PoolService {

    private static final Logger log = LoggerFactory.getLogger(PoolService.class);

    public record PoolFilter(String q, String betType, String status, LocalDate from, LocalDate to) {
    }

    /** A pool with its live totals. */
    public record PoolRow(BettingPool pool, long tickets, BigDecimal handle) {
    }

    /** A race with its wagering totals. */
    public record RaceRow(RaceRef race, long pools, long tickets, BigDecimal handle) {
    }

    private final BettingPoolRepository repository;
    private final WagerTicketRepository ticketRepository;
    private final WageringRaceRepository raceRepository;
    private final WageringSettings settings;
    private final AccountingEventPublisher publisher;
    private final TransactionTemplate tx;

    public PoolService(BettingPoolRepository repository, WagerTicketRepository ticketRepository,
                       WageringRaceRepository raceRepository, WageringSettings settings, AccountingEventPublisher publisher,
                       PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.ticketRepository = ticketRepository;
        this.raceRepository = raceRepository;
        this.settings = settings;
        this.publisher = publisher;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Page<BettingPool> search(PoolFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<BettingPool> export(PoolFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public BettingPool get(Long id) {
        return repository.findWithRace(id).orElseThrow(() -> new NotFoundException("Betting pool " + id));
    }

    public RaceRef race(Long raceId) {
        return raceRepository.findRace(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
    }

    public List<RaceEntryRef> runners(Long raceId) {
        return raceRepository.findEntries(raceId);
    }

    public List<RaceEntryRef> liveRunners(Long raceId) {
        return raceRepository.findEntries(raceId).stream().filter(e -> !e.isScratched()).toList();
    }

    /** Races of the period with their pool / ticket / handle totals. */
    public List<RaceRow> races(LocalDate from, LocalDate to) {
        List<RaceRef> races = raceRepository.findBetween(from, to);
        if (races.isEmpty()) {
            return List.of();
        }
        Map<Long, Object[]> totals = new HashMap<>();
        for (Object[] row : ticketRepository.totalsByRace(races.stream().map(RaceRef::getId).toList())) {
            totals.put((Long) row[0], row);
        }
        Map<Long, Long> poolCounts = new HashMap<>();
        for (RaceRef race : races) {
            poolCounts.put(race.getId(), (long) repository.findByRace(race.getId()).size());
        }
        List<RaceRow> rows = new ArrayList<>();
        for (RaceRef race : races) {
            Object[] t = totals.get(race.getId());
            rows.add(new RaceRow(race, poolCounts.get(race.getId()), t == null ? 0L : (Long) t[1],
                    t == null ? BigDecimal.ZERO : (BigDecimal) t[2]));
        }
        return rows;
    }

    public List<PoolRow> poolsOfRace(Long raceId) {
        Map<Long, Object[]> totals = new HashMap<>();
        for (Object[] row : ticketRepository.totalsByPool(raceId)) {
            totals.put((Long) row[0], row);
        }
        return repository.findByRace(raceId).stream().map(p -> {
            Object[] t = totals.get(p.getId());
            return new PoolRow(p, t == null ? 0L : (Long) t[1], t == null ? BigDecimal.ZERO : (BigDecimal) t[2]);
        }).toList();
    }

    public PoolRow row(BettingPool pool) {
        return new PoolRow(pool, ticketRepository.countByPool(pool.getId()), ticketRepository.handleOfPool(pool.getId()));
    }

    /** True while bets may be taken: race SCHEDULED / DECLARED and its start (venue time) still ahead. */
    public static boolean beforeOff(RaceRef race) {
        return race.isBeforeStart() && race.getScheduledStart().isAfter(race.getMeeting().getVenue().localNow());
    }

    /** Opens the missing pools of a race (betType null = all six); returns how many were opened. */
    @Transactional
    public int open(Long raceId, String betType) {
        RaceRef race = race(raceId);
        if (!beforeOff(race)) {
            throw new IllegalStateException(race.getLabel() + " is " + race.getStatus() + " (start "
                    + race.getScheduledStart().toLocalTime() + " venue time) - pools can only be opened before the off.");
        }
        Long entityId = race.getMeeting().getVenue().getEntityId();
        List<BetType> types = betType == null || betType.isBlank() ? List.of(BetType.values()) : List.of(BetType.parse(betType));
        int opened = 0;
        for (BetType type : types) {
            if (repository.findByRaceAndType(raceId, type.name()).isPresent()) {
                continue;
            }
            BettingPool pool = new BettingPool();
            pool.setRace(race);
            pool.setBetType(type.name());
            pool.setCurrency(settings.currency(entityId));
            pool.setTakeoutPct(settings.takeoutPct(entityId, type));
            pool.setStatus(PoolStatus.OPEN.name());
            pool.setOpenedAt(nowUtc());
            repository.save(pool);
            opened++;
        }
        return opened;
    }

    @Transactional
    public BettingPool suspend(Long id, Long expectedVersion) {
        BettingPool pool = lock(id, expectedVersion);
        if (!pool.is(PoolStatus.OPEN)) {
            throw new IllegalStateException("Only an OPEN pool can be suspended.");
        }
        pool.setStatus(PoolStatus.SUSPENDED.name());
        return repository.save(pool);
    }

    @Transactional
    public BettingPool resume(Long id, Long expectedVersion) {
        BettingPool pool = lock(id, expectedVersion);
        if (!pool.is(PoolStatus.SUSPENDED)) {
            throw new IllegalStateException("Only a SUSPENDED pool can be resumed.");
        }
        if (!beforeOff(pool.getRace())) {
            throw new IllegalStateException("The race is off - the pool can no longer take bets.");
        }
        pool.setStatus(PoolStatus.OPEN.name());
        return repository.save(pool);
    }

    @Transactional
    public BettingPool close(Long id, Long expectedVersion) {
        BettingPool pool = lock(id, expectedVersion);
        return closeLocked(pool);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BettingPool closeLocked(BettingPool pool) {
        if (!pool.is(PoolStatus.OPEN) && !pool.is(PoolStatus.SUSPENDED)) {
            throw new IllegalStateException("Only an OPEN or SUSPENDED pool can be closed.");
        }
        pool.setStatus(PoolStatus.CLOSED.name());
        pool.setClosedAt(nowUtc());
        return repository.save(pool);
    }

    /** Voids the pool and refunds every issued ticket; returns the number of tickets refunded. */
    @Transactional
    public int voidPool(Long id, Long expectedVersion) {
        BettingPool pool = lock(id, expectedVersion);
        return voidLocked(pool);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int voidLocked(BettingPool pool) {
        if (pool.is(PoolStatus.SETTLED) || pool.is(PoolStatus.VOID)) {
            throw new IllegalStateException("A " + pool.getStatus() + " pool cannot be voided.");
        }
        int refunded = 0;
        for (WagerTicket ticket : ticketRepository.findByPoolAndStatus(pool.getId(), TicketStatus.ISSUED.name())) {
            refund(ticket, pool, "pool voided");
            refunded++;
        }
        pool.setStatus(PoolStatus.VOID.name());
        if (pool.getClosedAt() == null) {
            pool.setClosedAt(nowUtc());
        }
        repository.save(pool);
        return refunded;
    }

    /** Marks the ticket REFUNDED and posts WAGER_REFUND (Dr pool liability / Cr cash). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refund(WagerTicket ticket, BettingPool pool, String reason) {
        ticket.setStatus(TicketStatus.REFUNDED.name());
        ticketRepository.save(ticket);
        RaceRef race = pool.getRace();
        publisher.publish(race.getMeeting().getVenue().getEntityId(), "WAGER_REFUND", ticket.getTicketNumber() + "-RF",
                race.getMeeting().getMeetingDate(), ticket.getCurrency(), ticket.getStakeAmount(),
                ticket.getPurchaser() == null ? null : ticket.getPurchaser().getId(),
                "Refund " + ticket.getTicketNumber() + " " + pool.getLabel() + " (" + reason + ")");
    }

    /**
     * Every 30 s: closes pools whose race is off and voids the pools of a cancelled race.
     * Each pool in its own transaction so one failure does not hold up the rest.
     */
    @Scheduled(initialDelayString = "${turfclub.wagering.auto-close-initial-delay-ms:20000}",
               fixedDelayString = "${turfclub.wagering.auto-close-delay-ms:30000}")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void autoClose() {
        ActorContext.runAs("system:pool-close", () -> {
            List<BettingPool> candidates;
            try {
                candidates = repository.findTakingBets();
            } catch (RuntimeException ex) {
                log.warn("Pool auto-close skipped: {}", ex.getMessage());
                return;
            }
            for (BettingPool candidate : candidates) {
                RaceRef race = candidate.getRace();
                boolean cancelled = race.isCancelled();
                if (!cancelled && beforeOff(race)) {
                    continue;
                }
                try {
                    tx.executeWithoutResult(status -> {
                        BettingPool pool = repository.lockById(candidate.getId()).orElseThrow();
                        if (!pool.is(PoolStatus.OPEN) && !pool.is(PoolStatus.SUSPENDED)) {
                            return;
                        }
                        if (cancelled) {
                            int refunded = voidLocked(pool);
                            log.info("Pool {} voided - race cancelled, {} ticket(s) refunded", pool.getLabel(), refunded);
                        } else {
                            closeLocked(pool);
                            log.info("Pool {} closed at the off", pool.getLabel());
                        }
                    });
                } catch (RuntimeException ex) {
                    log.warn("Pool {} could not be closed: {}", candidate.getId(), ex.getMessage());
                }
            }
        });
    }

    private BettingPool lock(Long id, Long expectedVersion) {
        BettingPool pool = repository.lockById(id).orElseThrow(() -> new NotFoundException("Betting pool " + id));
        pool.assertVersion(expectedVersion);
        return pool;
    }

    static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC).withNano(0);
    }

    private Specification<BettingPool> spec(PoolFilter f) {
        return Specs.<BettingPool>all()
                .and(Specs.containsAny(f.q(), "race.raceName", "race.meeting.meetingCode"))
                .and(Specs.equal("betType", f.betType()))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("race.meeting.meetingDate", f.to()));
    }
}
