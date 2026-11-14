package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.BettingPool;
import com.rollingstone.turfclub.wagering.domain.PoolSettlement;
import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.domain.TicketSelection;
import com.rollingstone.turfclub.wagering.domain.TicketStatus;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.domain.WinningDividend;
import com.rollingstone.turfclub.wagering.integration.RacingClient;
import com.rollingstone.turfclub.wagering.repository.BettingPoolRepository;
import com.rollingstone.turfclub.wagering.repository.PoolSettlementRepository;
import com.rollingstone.turfclub.wagering.repository.TicketSelectionRepository;
import com.rollingstone.turfclub.wagering.repository.WagerTicketRepository;
import com.rollingstone.turfclub.wagering.repository.WinningDividendRepository;

/**
 * Settles pools from the result certified by racing-operations-service (GET /api/v1/races/{id}, status OFFICIAL).
 * Per pool: refunds (scratched selections, or nobody on the result), WON / LOST tickets, pool_settlement and
 * winning_dividend rows, then the accounting events in the same transaction:
 * TAKEOUT_REVENUE (takeout), DIVIDENDS_DECLARED (amount payable on winning tickets), BREAKAGE (net - payable)
 * or MINUS_POOL (payable - net), WAGER_REFUND per refunded ticket.
 */
@Service
@Transactional(readOnly = true)
public class SettlementService {

    public record SettlementFilter(String q, String betType, LocalDate from, LocalDate to) {
    }

    /** What settling one pool did. */
    public record PoolResult(BettingPool pool, PoolSettlement settlement, int winners, int losers, int refunded,
                             BigDecimal payable, String note) {
    }

    private final BettingPoolRepository poolRepository;
    private final WagerTicketRepository ticketRepository;
    private final TicketSelectionRepository selectionRepository;
    private final PoolSettlementRepository repository;
    private final WinningDividendRepository dividendRepository;
    private final PoolService poolService;
    private final RacingClient racing;
    private final DocumentNumberService numbers;
    private final AccountingEventPublisher publisher;

    public SettlementService(BettingPoolRepository poolRepository, WagerTicketRepository ticketRepository,
                             TicketSelectionRepository selectionRepository, PoolSettlementRepository repository,
                             WinningDividendRepository dividendRepository, PoolService poolService, RacingClient racing,
                             DocumentNumberService numbers, AccountingEventPublisher publisher) {
        this.poolRepository = poolRepository;
        this.ticketRepository = ticketRepository;
        this.selectionRepository = selectionRepository;
        this.repository = repository;
        this.dividendRepository = dividendRepository;
        this.poolService = poolService;
        this.racing = racing;
        this.numbers = numbers;
        this.publisher = publisher;
    }

    public Page<PoolSettlement> search(SettlementFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<PoolSettlement> export(SettlementFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public List<WinningDividend> dividends(Long settlementId) {
        return dividendRepository.findBySettlement(settlementId);
    }

    public List<WinningDividend> dividendsOfRace(Long raceId) {
        return dividendRepository.findByRace(raceId);
    }

    /** Settles one pool. */
    @Transactional
    public PoolResult settlePool(Long poolId, Long expectedVersion) {
        BettingPool pool = poolRepository.lockById(poolId).orElseThrow(() -> new NotFoundException("Betting pool " + poolId));
        pool.assertVersion(expectedVersion);
        RacingClient.Race race = officialRace(pool.getRace());
        return settleLocked(pool, race);
    }

    /** Settles every pool of the race still to settle (one call to race operations, all or nothing). */
    @Transactional
    public List<PoolResult> settleRace(Long raceId) {
        List<BettingPool> pools = poolRepository.findByRace(raceId).stream()
                .filter(p -> !p.is(PoolStatus.SETTLED) && !p.is(PoolStatus.VOID)).toList();
        if (pools.isEmpty()) {
            throw new IllegalStateException("Every pool of this race is already settled or void.");
        }
        RacingClient.Race race = officialRace(pools.get(0).getRace());
        List<PoolResult> results = new ArrayList<>();
        for (BettingPool candidate : pools) {
            BettingPool pool = poolRepository.lockById(candidate.getId()).orElseThrow();
            results.add(settleLocked(pool, race));
        }
        return results;
    }

    private RacingClient.Race officialRace(RaceRef ref) {
        RacingClient.Race race = racing.race(ref.getId());
        if (race == null || !race.isOfficial()) {
            throw new IllegalStateException(ref.getLabel() + " is " + (race == null ? "unknown" : race.status())
                    + " in race operations - pools are settled on the certified (OFFICIAL) result only.");
        }
        return race;
    }

    private PoolResult settleLocked(BettingPool pool, RacingClient.Race race) {
        if (pool.is(PoolStatus.SETTLED) || pool.is(PoolStatus.VOID)) {
            throw new IllegalStateException("The " + pool.getLabel() + " pool is already " + pool.getStatus() + ".");
        }
        if (pool.is(PoolStatus.OPEN) || pool.is(PoolStatus.SUSPENDED)) {
            poolService.closeLocked(pool); // the result is official: the pool is certainly closed by now
        }
        BetType type = pool.betTypeEnum();
        Map<Long, DividendCalculator.Runner> runners = runners(race);

        List<WagerTicket> tickets = ticketRepository.findByPoolAndStatus(pool.getId(), TicketStatus.ISSUED.name());
        Map<Long, WagerTicket> byId = new LinkedHashMap<>();
        for (WagerTicket t : tickets) {
            byId.put(t.getId(), t);
        }
        Map<Long, List<Long>> picks = new LinkedHashMap<>();
        if (!tickets.isEmpty()) {
            for (TicketSelection s : selectionRepository.findByTickets(new ArrayList<>(byId.keySet()))) {
                picks.computeIfAbsent(s.getTicket().getId(), k -> new ArrayList<>()).add(s.getEntry().getId());
            }
        }
        List<DividendCalculator.Bet> bets = new ArrayList<>();
        for (WagerTicket t : tickets) {
            bets.add(new DividendCalculator.Bet(t.getId(), t.getStakeAmount(), picks.getOrDefault(t.getId(), List.of())));
        }
        DividendCalculator.Outcome outcome = DividendCalculator.settle(type, pool.getTakeoutPct(), bets, runners);

        RaceRef ref = pool.getRace();
        Long entityId = ref.getMeeting().getVenue().getEntityId();
        LocalDate eventDate = ref.getMeeting().getMeetingDate();

        for (Long id : outcome.refunded()) {
            poolService.refund(byId.get(id), pool,
                    isScratchRefund(byId.get(id), picks, runners) ? "scratched runner" : "no ticket on the result");
        }
        for (Long id : outcome.payouts().keySet()) {
            WagerTicket t = byId.get(id);
            t.setStatus(TicketStatus.WON.name());
            ticketRepository.save(t);
        }
        for (Long id : outcome.losers()) {
            WagerTicket t = byId.get(id);
            t.setStatus(TicketStatus.LOST.name());
            ticketRepository.save(t);
        }

        PoolSettlement settlement = new PoolSettlement();
        settlement.setPool(pool);
        settlement.setGrossHandle(outcome.gross());
        settlement.setTakeoutAmount(outcome.takeout());
        settlement.setNetPool(outcome.net());
        settlement.setSettledAt(PoolService.nowUtc());
        settlement.setSettlementRef(numbers.next(entityId, "STL", eventDate));
        settlement = repository.save(settlement);
        for (DividendCalculator.Dividend d : outcome.dividends()) {
            WinningDividend dividend = new WinningDividend();
            dividend.setSettlement(settlement);
            dividend.setWinningCombination(d.combination());
            dividend.setUnitStake(DividendCalculator.UNIT);
            dividend.setDividendAmount(d.dividend());
            dividendRepository.save(dividend);
        }
        pool.setStatus(PoolStatus.SETTLED.name());
        poolRepository.save(pool);

        String ref0 = settlement.getSettlementRef();
        String what = race.label() + " " + type;
        String currency = pool.getCurrency();
        if (outcome.takeout().signum() > 0) {
            publisher.publish(entityId, "TAKEOUT_REVENUE", ref0, eventDate, currency, outcome.takeout(), null,
                    "Takeout " + pool.getTakeoutPct().stripTrailingZeros().toPlainString() + "% " + what + " (" + ref0 + ")");
        }
        if (outcome.payable().signum() > 0) {
            publisher.publish(entityId, "DIVIDENDS_DECLARED", ref0 + "-D", eventDate, currency, outcome.payable(), null,
                    "Dividends payable " + what + " (" + ref0 + ")");
        }
        BigDecimal breakage = outcome.breakage();
        if (breakage.signum() > 0) {
            publisher.publish(entityId, "BREAKAGE", ref0 + "-B", eventDate, currency, breakage, null,
                    "Breakage " + what + " (" + ref0 + ")");
        } else if (breakage.signum() < 0) {
            publisher.publish(entityId, "MINUS_POOL", ref0 + "-M", eventDate, currency, breakage.negate(), null,
                    "Minus pool topped up " + what + " (" + ref0 + ")");
        }
        return new PoolResult(pool, settlement, outcome.payouts().size(), outcome.losers().size(), outcome.refunded().size(),
                outcome.payable(), outcome.note());
    }

    private static boolean isScratchRefund(WagerTicket ticket, Map<Long, List<Long>> picks,
                                           Map<Long, DividendCalculator.Runner> runners) {
        if (ticket == null) {
            return false;
        }
        for (Long id : picks.getOrDefault(ticket.getId(), List.of())) {
            DividendCalculator.Runner r = runners.get(id);
            if (r == null || r.scratched()) {
                return true;
            }
        }
        return false;
    }

    /** Runners of the certified race: cloth, position (null if unplaced / disqualified), scratched. */
    static Map<Long, DividendCalculator.Runner> runners(RacingClient.Race race) {
        Map<Long, Integer> positions = new HashMap<>();
        if (race.results() != null) {
            for (RacingClient.Result r : race.results()) {
                if (!r.disqualified() && r.position() != null && r.officialAt() != null) {
                    positions.put(r.entryId(), r.position());
                }
            }
        }
        Map<Long, DividendCalculator.Runner> runners = new HashMap<>();
        if (race.runners() != null) {
            for (RacingClient.Runner r : race.runners()) {
                runners.put(r.entryId(), new DividendCalculator.Runner(r.entryId(),
                        r.saddlecloth() == null ? null : String.valueOf(r.saddlecloth()),
                        positions.get(r.entryId()), "SCRATCHED".equals(r.status())));
            }
        }
        return runners;
    }

    private Specification<PoolSettlement> spec(SettlementFilter f) {
        return Specs.<PoolSettlement>all()
                .and(Specs.containsAny(f.q(), "settlementRef", "pool.race.raceName", "pool.race.meeting.meetingCode"))
                .and(Specs.equal("pool.betType", f.betType()))
                .and(Specs.dateFrom("pool.race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("pool.race.meeting.meetingDate", f.to()));
    }
}
