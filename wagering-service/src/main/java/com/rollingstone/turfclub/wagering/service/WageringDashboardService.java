package com.rollingstone.turfclub.wagering.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.wagering.domain.PoolStatus;
import com.rollingstone.turfclub.wagering.domain.TicketStatus;
import com.rollingstone.turfclub.wagering.repository.BettingPoolRepository;
import com.rollingstone.turfclub.wagering.repository.WagerTicketRepository;

@Service
@Transactional(readOnly = true)
public class WageringDashboardService {

    /** value is a count, or an amount when money is true. */
    public record Stat(String label, BigDecimal value, boolean money, String icon, String link) {
    }

    private final BettingPoolRepository poolRepository;
    private final WagerTicketRepository ticketRepository;
    private final PoolService poolService;

    public WageringDashboardService(BettingPoolRepository poolRepository, WagerTicketRepository ticketRepository,
                                    PoolService poolService) {
        this.poolRepository = poolRepository;
        this.ticketRepository = ticketRepository;
        this.poolService = poolService;
    }

    public List<Stat> stats() {
        LocalDateTime since = LocalDate.now(ZoneOffset.UTC).atStartOfDay();
        List<Stat> stats = new ArrayList<>();
        stats.add(count("Open pools", poolRepository.countByStatus(PoolStatus.OPEN.name()), "bi-unlock", "/pools?status=OPEN"));
        stats.add(count("Tickets sold today (UTC)", ticketRepository.countSoldSince(since), "bi-ticket-perforated", "/tickets"));
        stats.add(new Stat("Handle today (UTC)", ticketRepository.handleSince(since), true, "bi-cash-stack", "/tickets"));
        stats.add(count("Closed - to settle", poolRepository.countByStatus(PoolStatus.CLOSED.name()), "bi-hourglass-split", "/pools?status=CLOSED"));
        stats.add(count("Settled pools", poolRepository.countByStatus(PoolStatus.SETTLED.name()), "bi-check2-circle", "/settlements"));
        stats.add(count("Winning tickets unpaid", ticketRepository.countByStatus(TicketStatus.WON.name()), "bi-trophy", "/tickets?status=WON"));
        return stats;
    }

    private static Stat count(String label, long value, String icon, String link) {
        return new Stat(label, BigDecimal.valueOf(value), false, icon, link);
    }

    public List<PoolService.RaceRow> upcoming() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return poolService.races(today.minusDays(1), today.plusDays(30));
    }
}
