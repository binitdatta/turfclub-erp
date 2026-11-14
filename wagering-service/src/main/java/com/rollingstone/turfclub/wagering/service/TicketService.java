package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.lookup.RaceEntryRef;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.wagering.domain.BetType;
import com.rollingstone.turfclub.wagering.domain.BettingPool;
import com.rollingstone.turfclub.wagering.domain.PoolSettlement;
import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.domain.TicketSelection;
import com.rollingstone.turfclub.wagering.domain.TicketStatus;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.domain.WinningDividend;
import com.rollingstone.turfclub.wagering.repository.BettingPoolRepository;
import com.rollingstone.turfclub.wagering.repository.PoolSettlementRepository;
import com.rollingstone.turfclub.wagering.repository.TicketSelectionRepository;
import com.rollingstone.turfclub.wagering.repository.WageringRaceRepository;
import com.rollingstone.turfclub.wagering.repository.WagerTicketRepository;
import com.rollingstone.turfclub.wagering.repository.WinningDividendRepository;

import jakarta.persistence.EntityManager;

/**
 * Ticket sales. A sale needs an OPEN pool, the race before the off, the right number of distinct runners from
 * the race (none scratched), a stake of at least MIN_STAKE in whole cents and a WAGER_CHANNEL channel.
 * The idempotency key makes a retried sale return the ticket already issued. Each sale posts WAGER_HANDLE
 * (Dr cash on hand / Cr pool liability) in the same transaction.
 */
@Service
@Transactional(readOnly = true)
public class TicketService {

    public static final String CHANNEL_DOMAIN = "WAGER_CHANNEL";

    public record TicketFilter(String q, String betType, String status, String channel, LocalDate from, LocalDate to) {
    }

    public record SaleRequest(Long raceId, String betType, List<Long> entryIds, BigDecimal stake, String channel,
                              Long purchaserPartyId, String idempotencyKey) {
    }

    public record Sale(WagerTicket ticket, boolean repeated) {
    }

    /** A settled winning ticket and what it pays (stake / unit x dividend). */
    public record Winner(WagerTicket ticket, String combination, BigDecimal dividend, BigDecimal payout) {
    }

    private final WagerTicketRepository repository;
    private final TicketSelectionRepository selectionRepository;
    private final BettingPoolRepository poolRepository;
    private final PoolSettlementRepository settlementRepository;
    private final WinningDividendRepository dividendRepository;
    private final WageringRaceRepository raceRepository;
    private final WageringSettings settings;
    private final RefDataService refData;
    private final DocumentNumberService numbers;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public TicketService(WagerTicketRepository repository, TicketSelectionRepository selectionRepository,
                         BettingPoolRepository poolRepository, PoolSettlementRepository settlementRepository,
                         WinningDividendRepository dividendRepository, WageringRaceRepository raceRepository,
                         WageringSettings settings, RefDataService refData, DocumentNumberService numbers,
                         AccountingEventPublisher publisher, EntityManager entityManager) {
        this.repository = repository;
        this.selectionRepository = selectionRepository;
        this.poolRepository = poolRepository;
        this.settlementRepository = settlementRepository;
        this.dividendRepository = dividendRepository;
        this.raceRepository = raceRepository;
        this.settings = settings;
        this.refData = refData;
        this.numbers = numbers;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public Page<WagerTicket> search(TicketFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<WagerTicket> export(TicketFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public WagerTicket get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Ticket " + id));
    }

    public List<TicketSelection> selections(Long ticketId) {
        return selectionRepository.findByTicket(ticketId);
    }

    public List<WagerTicket> ofPool(Long poolId) {
        return repository.findByPool(poolId);
    }

    /** "3-5 (Thunder Road, Midnight Rose)" per ticket, for grids. */
    public Map<Long, String> selectionLabels(List<WagerTicket> tickets) {
        Map<Long, String> labels = new HashMap<>();
        if (tickets.isEmpty()) {
            return labels;
        }
        Map<Long, List<TicketSelection>> byTicket = new LinkedHashMap<>();
        for (TicketSelection s : selectionRepository.findByTickets(tickets.stream().map(WagerTicket::getId).toList())) {
            byTicket.computeIfAbsent(s.getTicket().getId(), k -> new ArrayList<>()).add(s);
        }
        for (WagerTicket t : tickets) {
            labels.put(t.getId(), label(t.getPool().getBetType(), byTicket.getOrDefault(t.getId(), List.of())));
        }
        return labels;
    }

    static String label(String betType, List<TicketSelection> selections) {
        String sep = BetType.QUINELLA.name().equals(betType) ? "/" : "-";
        List<String> cloths = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (TicketSelection s : selections) {
            RaceEntryRef e = s.getEntry();
            cloths.add(e.getSaddleclothNo() == null ? "E" + e.getId() : String.valueOf(e.getSaddleclothNo()));
            names.add(e.getHorse() == null ? "?" : e.getHorse().getRegisteredName());
        }
        return String.join(sep, cloths) + " (" + String.join(", ", names) + ")";
    }

    @Transactional
    public Sale sell(SaleRequest request) {
        String key = request.idempotencyKey() == null ? "" : request.idempotencyKey().trim();
        if (key.isEmpty() || key.length() > 100) {
            throw new IllegalArgumentException("An idempotency key (1-100 characters) is required for every sale.");
        }
        WagerTicket existing = repository.findByIdempotencyKey(key).orElse(null);
        if (existing != null) {
            if (!existing.getPool().getRace().getId().equals(request.raceId())
                    || !existing.getPool().getBetType().equals(BetType.parse(request.betType()).name())) {
                throw new IllegalArgumentException("Idempotency key " + key + " was already used for ticket "
                        + existing.getTicketNumber() + " in another pool.");
            }
            return new Sale(existing, true);
        }

        BetType type = BetType.parse(request.betType());
        if (request.raceId() == null) {
            throw new IllegalArgumentException("Select the race.");
        }
        BettingPool candidate = poolRepository.findByRaceAndType(request.raceId(), type.name())
                .orElseThrow(() -> new IllegalStateException("No " + type + " pool is open for this race."));
        BettingPool pool = poolRepository.lockById(candidate.getId()).orElseThrow();
        RaceRef race = pool.getRace();
        if (!pool.is(PoolStatus.OPEN)) {
            throw new IllegalStateException("The " + pool.getLabel() + " pool is " + pool.getStatus() + " - no sales.");
        }
        if (!PoolService.beforeOff(race)) {
            throw new IllegalStateException(race.getLabel() + " is off (" + race.getStatus() + ", start "
                    + race.getScheduledStart().toLocalTime() + " venue time) - betting has closed.");
        }

        Long entityId = race.getMeeting().getVenue().getEntityId();
        BigDecimal stake = request.stake();
        if (stake == null || stake.signum() <= 0) {
            throw new IllegalArgumentException("Enter the stake.");
        }
        if (stake.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("The stake must be in whole cents.");
        }
        BigDecimal minStake = settings.minStake(entityId);
        if (stake.compareTo(minStake) < 0) {
            throw new IllegalArgumentException("The minimum stake is " + minStake + " " + pool.getCurrency() + ".");
        }
        String channel = request.channel() == null ? "" : request.channel().trim().toUpperCase(Locale.ROOT);
        if (!refData.isValidKey(CHANNEL_DOMAIN, channel)) {
            throw new IllegalArgumentException("Unknown sales channel '" + request.channel() + "' (reference data WAGER_CHANNEL).");
        }

        List<Long> entryIds = request.entryIds() == null ? List.of()
                : request.entryIds().stream().filter(id -> id != null).toList();
        if (entryIds.size() != type.getSelections()) {
            throw new IllegalArgumentException(type + " needs " + type.getSelections() + " runner(s) - "
                    + entryIds.size() + " selected.");
        }
        Set<Long> distinct = new HashSet<>(entryIds);
        if (distinct.size() != entryIds.size()) {
            throw new IllegalArgumentException("A runner can only be picked once on a ticket.");
        }
        Map<Long, RaceEntryRef> runners = new HashMap<>();
        for (RaceEntryRef e : raceRepository.findEntries(race.getId())) {
            runners.put(e.getId(), e);
        }
        List<RaceEntryRef> picked = new ArrayList<>();
        for (Long id : entryIds) {
            RaceEntryRef entry = runners.get(id);
            if (entry == null) {
                throw new IllegalArgumentException("Runner " + id + " is not in " + race.getLabel() + ".");
            }
            if (entry.isScratched()) {
                throw new IllegalArgumentException(entry.getLabel() + " has been scratched.");
            }
            picked.add(entry);
        }

        WagerTicket ticket = new WagerTicket();
        ticket.setPool(pool);
        ticket.setTicketNumber(numbers.next(entityId, "TKT", race.getMeeting().getMeetingDate()));
        ticket.setSoldAt(PoolService.nowUtc());
        ticket.setStakeAmount(stake.setScale(2));
        ticket.setCurrency(pool.getCurrency());
        ticket.setChannel(channel);
        ticket.setIdempotencyKey(key);
        ticket.setStatus(TicketStatus.ISSUED.name());
        if (request.purchaserPartyId() != null) {
            PartyRef purchaser = entityManager.find(PartyRef.class, request.purchaserPartyId());
            if (purchaser == null) {
                throw new IllegalArgumentException("Party " + request.purchaserPartyId() + " does not exist.");
            }
            ticket.setPurchaser(purchaser);
        }
        short order = 1;
        for (RaceEntryRef entry : picked) {
            TicketSelection selection = new TicketSelection();
            selection.setTicket(ticket);
            selection.setLegNo((short) 1);
            selection.setSelectionOrder(order++);
            selection.setEntry(entry);
            ticket.getSelections().add(selection);
        }
        WagerTicket saved = repository.save(ticket);
        publisher.publish(entityId, "WAGER_HANDLE", saved.getTicketNumber(), race.getMeeting().getMeetingDate(),
                saved.getCurrency(), saved.getStakeAmount(), request.purchaserPartyId(),
                shorten("Ticket " + saved.getTicketNumber() + " " + pool.getLabel() + " " + label(type.name(), saved.getSelections())));
        return new Sale(saved, false);
    }

    /** Winning tickets of a settled race with their payouts (prizes-settlement-service raises payouts from these). */
    public List<Winner> winnersOfRace(Long raceId) {
        List<WagerTicket> tickets = repository.findWinnersOfRace(raceId);
        if (tickets.isEmpty()) {
            return List.of();
        }
        Map<Long, Map<String, BigDecimal>> dividendsByPool = new HashMap<>();
        for (WinningDividend d : dividendRepository.findByRace(raceId)) {
            dividendsByPool.computeIfAbsent(d.getSettlement().getPool().getId(), k -> new HashMap<>())
                    .put(d.getWinningCombination(), d.getDividendAmount());
        }
        Map<Long, List<TicketSelection>> byTicket = new LinkedHashMap<>();
        for (TicketSelection s : selectionRepository.findByTickets(tickets.stream().map(WagerTicket::getId).toList())) {
            byTicket.computeIfAbsent(s.getTicket().getId(), k -> new ArrayList<>()).add(s);
        }
        List<Winner> winners = new ArrayList<>();
        for (WagerTicket t : tickets) {
            String combination = combination(t.getPool().betTypeEnum(), byTicket.getOrDefault(t.getId(), List.of()));
            BigDecimal dividend = dividendsByPool.getOrDefault(t.getPool().getId(), Map.of()).get(combination);
            if (dividend == null) {
                throw new IllegalStateException("Ticket " + t.getTicketNumber() + " is " + t.getStatus()
                        + " but no dividend was declared for " + combination + ".");
            }
            winners.add(new Winner(t, combination, dividend, DividendCalculator.payout(t.getStakeAmount(), dividend)));
        }
        return winners;
    }

    public Winner winner(Long ticketId) {
        WagerTicket t = get(ticketId);
        if (!t.is(TicketStatus.WON) && !t.is(TicketStatus.PAID)) {
            return null;
        }
        return winnersOfRace(t.getPool().getRace().getId()).stream()
                .filter(w -> w.ticket().getId().equals(ticketId)).findFirst().orElse(null);
    }

    public PoolSettlement settlementOf(Long poolId) {
        return settlementRepository.findByPool(poolId).orElse(null);
    }

    /** Same key as the declared dividends: cloth numbers, "-" ordered, "/" quinella (sorted). */
    static String combination(BetType type, List<TicketSelection> selections) {
        Map<Long, DividendCalculator.Runner> runners = new HashMap<>();
        List<Long> ids = new ArrayList<>();
        for (TicketSelection s : selections) {
            RaceEntryRef e = s.getEntry();
            ids.add(e.getId());
            runners.put(e.getId(), new DividendCalculator.Runner(e.getId(),
                    e.getSaddleclothNo() == null ? null : String.valueOf(e.getSaddleclothNo()), null, false));
        }
        return DividendCalculator.combination(type, ids, runners);
    }

    /** prizes-settlement-service paid the winning ticket at the window: WON -> PAID (repeat calls are harmless). */
    @Transactional
    public WagerTicket markPaid(Long ticketId) {
        WagerTicket ticket = repository.lockById(ticketId).orElseThrow(() -> new NotFoundException("Ticket " + ticketId));
        if (ticket.is(TicketStatus.PAID)) {
            return ticket;
        }
        if (!ticket.is(TicketStatus.WON)) {
            throw new IllegalStateException("Ticket " + ticket.getTicketNumber() + " is " + ticket.getStatus()
                    + " - only a WON ticket can be paid.");
        }
        ticket.setStatus(TicketStatus.PAID.name());
        return repository.save(ticket);
    }

    static String shorten(String text) {
        return text.length() <= 250 ? text : text.substring(0, 247) + "...";
    }

    private Specification<WagerTicket> spec(TicketFilter f) {
        return Specs.<WagerTicket>all()
                .and(Specs.containsAny(f.q(), "ticketNumber", "pool.race.raceName", "pool.race.meeting.meetingCode"))
                .and(Specs.equal("pool.betType", f.betType()))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("channel", f.channel()))
                .and(Specs.dateFrom("pool.race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("pool.race.meeting.meetingDate", f.to()));
    }
}
