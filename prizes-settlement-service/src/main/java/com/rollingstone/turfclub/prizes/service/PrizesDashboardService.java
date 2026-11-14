package com.rollingstone.turfclub.prizes.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.prizes.domain.AwardStatus;
import com.rollingstone.turfclub.prizes.domain.PayoutStatus;
import com.rollingstone.turfclub.prizes.repository.PrizeAwardRepository;
import com.rollingstone.turfclub.prizes.repository.TicketPayoutRepository;

@Service
@Transactional(readOnly = true)
public class PrizesDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final PrizeAwardRepository awardRepository;
    private final TicketPayoutRepository payoutRepository;
    private final ScheduleService scheduleService;

    public PrizesDashboardService(PrizeAwardRepository awardRepository, TicketPayoutRepository payoutRepository,
                                  ScheduleService scheduleService) {
        this.awardRepository = awardRepository;
        this.payoutRepository = payoutRepository;
        this.scheduleService = scheduleService;
    }

    public List<Stat> stats() {
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Awards to approve", awardRepository.countByStatus(AwardStatus.CALCULATED.name()), "bi-hourglass-split", "/awards?status=CALCULATED"));
        stats.add(new Stat("Awards to pay", awardRepository.countByStatus(AwardStatus.APPROVED.name()), "bi-cash-coin", "/awards?status=APPROVED"));
        stats.add(new Stat("Awards paid", awardRepository.countByStatus(AwardStatus.PAID.name()), "bi-trophy", "/awards?status=PAID"));
        stats.add(new Stat("Payouts pending", payoutRepository.countByStatus(PayoutStatus.PENDING.name()), "bi-ticket-perforated", "/payouts?status=PENDING"));
        stats.add(new Stat("Payouts to pay", payoutRepository.countByStatus(PayoutStatus.APPROVED.name()), "bi-cash-stack", "/payouts?status=APPROVED"));
        stats.add(new Stat("Payouts paid", payoutRepository.countByStatus(PayoutStatus.PAID.name()), "bi-check2-circle", "/payouts?status=PAID"));
        return stats;
    }

    public List<ScheduleService.RaceRow> races() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return scheduleService.races(today.minusDays(14), today.plusDays(30));
    }
}
