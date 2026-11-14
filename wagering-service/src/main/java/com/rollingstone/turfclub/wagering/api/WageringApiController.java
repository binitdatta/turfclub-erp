package com.rollingstone.turfclub.wagering.api;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.wagering.domain.BettingPool;
import com.rollingstone.turfclub.wagering.domain.TicketSelection;
import com.rollingstone.turfclub.wagering.domain.WagerTicket;
import com.rollingstone.turfclub.wagering.domain.WinningDividend;
import com.rollingstone.turfclub.wagering.service.PoolService;
import com.rollingstone.turfclub.wagering.service.SettlementService;
import com.rollingstone.turfclub.wagering.service.TicketService;
import com.rollingstone.turfclub.wagering.service.TicketService.Sale;
import com.rollingstone.turfclub.wagering.service.TicketService.SaleRequest;
import com.rollingstone.turfclub.wagering.service.TicketService.Winner;

/**
 * Wagering REST API (bearer tokens).
 * <ul>
 *   <li>GET  /api/v1/races/{raceId}/pools - pools with totals and declared dividends (SVC_READ / WAGERING_VIEW)</li>
 *   <li>GET  /api/v1/races/{raceId}/winning-tickets - WON / PAID tickets with payouts (prizes-settlement-service)</li>
 *   <li>GET  /api/v1/tickets/{id}</li>
 *   <li>POST /api/v1/tickets - sell a ticket: WAGERING_MANAGE or a sales channel client (turfclub.wagering.sales-clients).
 *       201 = sold, 200 = the idempotency key was already used (the same ticket is returned)</li>
 *   <li>POST /api/v1/tickets/{id}/paid - WON -> PAID: WAGERING_MANAGE or prizes-settlement-service</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1")
public class WageringApiController {

    public record DividendDto(String combination, BigDecimal unitStake, BigDecimal dividend) {
        static DividendDto of(WinningDividend d) {
            return new DividendDto(d.getWinningCombination(), d.getUnitStake(), d.getDividendAmount());
        }
    }

    public record PoolDto(Long id, Long raceId, String race, String betType, String currency, BigDecimal takeoutPct,
                          String status, LocalDateTime openedAt, LocalDateTime closedAt, long tickets, BigDecimal handle,
                          List<DividendDto> dividends) {
    }

    public record SelectionDto(int order, Long entryId, Integer saddlecloth, String horse) {
        static SelectionDto of(TicketSelection s) {
            return new SelectionDto(s.getSelectionOrder().intValue(), s.getEntry().getId(),
                    s.getEntry().getSaddleclothNo() == null ? null : s.getEntry().getSaddleclothNo().intValue(),
                    s.getEntry().getHorse() == null ? null : s.getEntry().getHorse().getRegisteredName());
        }
    }

    public record TicketDto(Long id, String ticketNumber, Long poolId, Long raceId, String race, String betType,
                            BigDecimal stake, String currency, String channel, String status, LocalDateTime soldAt,
                            Long purchaserPartyId, String idempotencyKey, List<SelectionDto> selections) {
    }

    public record WinnerDto(Long ticketId, String ticketNumber, Long poolId, Long raceId, String race, String betType,
                            String combination, BigDecimal stake, BigDecimal dividend, BigDecimal payout, String currency,
                            String status, Long purchaserPartyId) {
        static WinnerDto of(Winner w) {
            WagerTicket t = w.ticket();
            BettingPool p = t.getPool();
            return new WinnerDto(t.getId(), t.getTicketNumber(), p.getId(), p.getRace().getId(), p.getRace().getFullLabel(),
                    p.getBetType(), w.combination(), t.getStakeAmount(), w.dividend(), w.payout(), t.getCurrency(),
                    t.getStatus(), t.getPurchaser() == null ? null : t.getPurchaser().getId());
        }
    }

    public record SaleDto(Long raceId, String betType, List<Long> entryIds, BigDecimal stake, String channel,
                          Long purchaserPartyId, String idempotencyKey) {
    }

    public record PaidDto(String paymentReference) {
    }

    private final PoolService poolService;
    private final TicketService ticketService;
    private final SettlementService settlementService;

    public WageringApiController(PoolService poolService, TicketService ticketService, SettlementService settlementService) {
        this.poolService = poolService;
        this.ticketService = ticketService;
        this.settlementService = settlementService;
    }

    @GetMapping("/races/{raceId}/pools")
    public List<PoolDto> pools(@PathVariable("raceId") Long raceId) {
        poolService.race(raceId);
        List<WinningDividend> dividends = settlementService.dividendsOfRace(raceId);
        return poolService.poolsOfRace(raceId).stream().map(r -> {
            BettingPool p = r.pool();
            List<DividendDto> own = dividends.stream().filter(d -> d.getSettlement().getPool().getId().equals(p.getId()))
                    .map(DividendDto::of).toList();
            return new PoolDto(p.getId(), p.getRace().getId(), p.getRace().getFullLabel(), p.getBetType(), p.getCurrency(),
                    p.getTakeoutPct(), p.getStatus(), p.getOpenedAt(), p.getClosedAt(), r.tickets(), r.handle(), own);
        }).toList();
    }

    @GetMapping("/races/{raceId}/winning-tickets")
    public List<WinnerDto> winningTickets(@PathVariable("raceId") Long raceId) {
        poolService.race(raceId);
        return ticketService.winnersOfRace(raceId).stream().map(WinnerDto::of).toList();
    }

    @GetMapping("/tickets/{id}")
    public TicketDto ticket(@PathVariable("id") Long id) {
        return dto(ticketService.get(id));
    }

    @PostMapping("/tickets")
    @PreAuthorize("@wagering.canSell(authentication)")
    public ResponseEntity<TicketDto> sell(@RequestBody SaleDto request) {
        Sale sale = ticketService.sell(new SaleRequest(request.raceId(), request.betType(), request.entryIds(), request.stake(),
                request.channel(), request.purchaserPartyId(), request.idempotencyKey()));
        return ResponseEntity.status(sale.repeated() ? HttpStatus.OK : HttpStatus.CREATED).body(dto(ticketService.get(sale.ticket().getId())));
    }

    @PostMapping("/tickets/{id}/paid")
    @PreAuthorize("@wagering.canMarkPaid(authentication)")
    public TicketDto paid(@PathVariable("id") Long id, @RequestBody(required = false) PaidDto body) {
        ticketService.markPaid(id);
        return dto(ticketService.get(id));
    }

    private TicketDto dto(WagerTicket t) {
        BettingPool p = t.getPool();
        return new TicketDto(t.getId(), t.getTicketNumber(), p.getId(), p.getRace().getId(), p.getRace().getFullLabel(),
                p.getBetType(), t.getStakeAmount(), t.getCurrency(), t.getChannel(), t.getStatus(), t.getSoldAt(),
                t.getPurchaser() == null ? null : t.getPurchaser().getId(), t.getIdempotencyKey(),
                ticketService.selections(t.getId()).stream().map(SelectionDto::of).toList());
    }
}
