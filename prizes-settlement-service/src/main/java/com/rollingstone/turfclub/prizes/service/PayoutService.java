package com.rollingstone.turfclub.prizes.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.lookup.RaceRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.prizes.domain.PayoutStatus;
import com.rollingstone.turfclub.prizes.domain.TicketPayout;
import com.rollingstone.turfclub.prizes.domain.WagerTicketRef;
import com.rollingstone.turfclub.prizes.integration.SettlementClients;
import com.rollingstone.turfclub.prizes.integration.SettlementClients.WinningTicket;
import com.rollingstone.turfclub.prizes.repository.PrizesRaceRepository;
import com.rollingstone.turfclub.prizes.repository.TicketPayoutRepository;

import jakarta.persistence.EntityManager;

/**
 * Ticket payouts. "Load winning tickets" asks wagering-service for the WON tickets of a settled race and raises one
 * PENDING payout each, with withholding on large winnings (TICKET_WITHHOLDING_*). A payout with withholding needs an
 * identified winner (beneficiary) before approval. Paying it tells wagering-service (ticket WON -> PAID) and posts
 * TICKET_PAYOUT (cash paid, Dr dividends payable / Cr cash on hand) and TICKET_TAX_WITHHELD (Dr dividends payable /
 * Cr withholding tax payable).
 */
@Service
@Transactional(readOnly = true)
public class PayoutService {

    public record PayoutFilter(String q, String status, LocalDate from, LocalDate to) {
    }

    private final TicketPayoutRepository repository;
    private final PrizesRaceRepository raceRepository;
    private final SettlementClients clients;
    private final PrizeSettings settings;
    private final DocumentNumberService numbers;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public PayoutService(TicketPayoutRepository repository, PrizesRaceRepository raceRepository, SettlementClients clients,
                         PrizeSettings settings, DocumentNumberService numbers, AccountingEventPublisher publisher,
                         EntityManager entityManager) {
        this.repository = repository;
        this.raceRepository = raceRepository;
        this.clients = clients;
        this.settings = settings;
        this.numbers = numbers;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public Page<TicketPayout> search(PayoutFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<TicketPayout> export(PayoutFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public TicketPayout get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Ticket payout " + id));
    }

    public List<TicketPayout> ofRace(Long raceId) {
        return repository.findByRace(raceId);
    }

    public TicketPayout ofTicket(Long ticketId) {
        return repository.findByTicket(ticketId).orElse(null);
    }

    /** Raises PENDING payouts for the WON tickets of the race not yet raised; returns how many. */
    @Transactional
    public int load(Long raceId) {
        RaceRef race = raceRepository.findRace(raceId).orElseThrow(() -> new NotFoundException("Race " + raceId));
        Long entityId = race.getMeeting().getVenue().getEntityId();
        BigDecimal pct = settings.ticketWithholdingPct(entityId);
        BigDecimal threshold = settings.ticketWithholdingThreshold(entityId);
        BigDecimal odds = settings.ticketWithholdingOdds(entityId);
        int raised = 0;
        List<WinningTicket> winners = clients.winningTickets(raceId);
        for (WinningTicket w : winners) {
            if (!"WON".equals(w.status()) || repository.findByTicket(w.ticketId()).isPresent()) {
                continue;
            }
            WagerTicketRef ticket = entityManager.find(WagerTicketRef.class, w.ticketId());
            if (ticket == null) {
                continue;
            }
            BigDecimal tax = PrizeCalculator.ticketWithholding(w.payout(), w.stake(), pct, threshold, odds);
            TicketPayout payout = new TicketPayout();
            payout.setTicket(ticket);
            if (w.purchaserPartyId() != null) {
                payout.setBeneficiary(entityManager.find(PartyRef.class, w.purchaserPartyId()));
            }
            payout.setGrossAmount(w.payout());
            payout.setTaxWithheld(tax);
            payout.setPaidAmount(w.payout().subtract(tax));
            payout.setStatus(PayoutStatus.PENDING.name());
            repository.save(payout);
            raised++;
        }
        if (winners.isEmpty()) {
            throw new IllegalStateException("Wagering has no winning ticket for " + race.getLabel()
                    + " - are its pools settled?");
        }
        return raised;
    }

    @Transactional
    public TicketPayout setBeneficiary(Long id, Long expectedVersion, Long partyId) {
        TicketPayout payout = lock(id, expectedVersion);
        if (!payout.is(PayoutStatus.PENDING)) {
            throw new IllegalStateException("The winner can only be changed while the payout is PENDING.");
        }
        PartyRef party = partyId == null ? null : entityManager.find(PartyRef.class, partyId);
        if (partyId != null && party == null) {
            throw new IllegalArgumentException("Party " + partyId + " does not exist.");
        }
        payout.setBeneficiary(party);
        return repository.save(payout);
    }

    @Transactional
    public TicketPayout approve(Long id, Long expectedVersion) {
        TicketPayout payout = lock(id, expectedVersion);
        if (!payout.is(PayoutStatus.PENDING)) {
            throw new IllegalStateException("Only a PENDING payout can be approved.");
        }
        if (payout.getTaxWithheld().signum() > 0 && payout.getBeneficiary() == null) {
            throw new IllegalStateException("Tax is withheld on this payout - identify the winner (beneficiary) first.");
        }
        payout.setStatus(PayoutStatus.APPROVED.name());
        return repository.save(payout);
    }

    /** Pays at the window: wagering marks the ticket PAID, then the payout is PAID and posted. */
    @Transactional
    public TicketPayout pay(Long id, Long expectedVersion) {
        TicketPayout payout = lock(id, expectedVersion);
        if (!payout.is(PayoutStatus.APPROVED)) {
            throw new IllegalStateException("Only an APPROVED payout can be paid.");
        }
        RaceRef race = payout.getTicket().getPool().getRace();
        Long entityId = race.getMeeting().getVenue().getEntityId();
        LocalDate today = race.getMeeting().getVenue().localNow().toLocalDate();
        String reference = numbers.next(entityId, "PAY", today);
        clients.markTicketPaid(payout.getTicket().getId(), reference);

        payout.setStatus(PayoutStatus.PAID.name());
        payout.setPaidAt(LocalDateTime.now(ZoneOffset.UTC).withNano(0));
        payout.setPaymentReference(reference);
        repository.save(payout);

        String ticketNo = payout.getTicket().getTicketNumber();
        Long partyId = payout.getBeneficiary() == null ? null : payout.getBeneficiary().getId();
        String currency = payout.getTicket().getCurrency();
        if (payout.getPaidAmount().signum() > 0) {
            publisher.publish(entityId, "TICKET_PAYOUT", reference, today, currency, payout.getPaidAmount(), partyId,
                    "Ticket " + ticketNo + " paid " + race.getFullLabel());
        }
        if (payout.getTaxWithheld().signum() > 0) {
            publisher.publish(entityId, "TICKET_TAX_WITHHELD", reference + "-T", today, currency, payout.getTaxWithheld(), partyId,
                    "Tax withheld on ticket " + ticketNo + " " + race.getFullLabel());
        }
        return payout;
    }

    @Transactional
    public TicketPayout cancel(Long id, Long expectedVersion) {
        TicketPayout payout = lock(id, expectedVersion);
        if (!payout.is(PayoutStatus.PENDING) && !payout.is(PayoutStatus.APPROVED)) {
            throw new IllegalStateException("Only a PENDING or APPROVED payout can be cancelled.");
        }
        payout.setStatus(PayoutStatus.CANCELLED.name());
        return repository.save(payout);
    }

    private TicketPayout lock(Long id, Long expectedVersion) {
        TicketPayout payout = repository.lockById(id).orElseThrow(() -> new NotFoundException("Ticket payout " + id));
        payout.assertVersion(expectedVersion);
        return payout;
    }

    private Specification<TicketPayout> spec(PayoutFilter f) {
        return Specs.<TicketPayout>all()
                .and(Specs.containsAny(f.q(), "ticket.ticketNumber", "paymentReference", "ticket.pool.race.raceName",
                        "ticket.pool.race.meeting.meetingCode"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.dateFrom("ticket.pool.race.meeting.meetingDate", f.from()))
                .and(Specs.dateTo("ticket.pool.race.meeting.meetingDate", f.to()));
    }
}
