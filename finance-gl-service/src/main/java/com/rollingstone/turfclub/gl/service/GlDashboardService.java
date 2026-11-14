package com.rollingstone.turfclub.gl.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.repository.FiscalPeriodRepository;
import com.rollingstone.turfclub.gl.repository.GlAccountRepository;
import com.rollingstone.turfclub.gl.repository.JournalRepository;
import com.rollingstone.turfclub.gl.repository.OutboxEventViewRepository;

@Service
@Transactional(readOnly = true)
public class GlDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final GlAccountRepository accountRepository;
    private final FiscalPeriodRepository periodRepository;
    private final JournalRepository journalRepository;
    private final OutboxEventViewRepository outboxRepository;

    public GlDashboardService(GlAccountRepository accountRepository, FiscalPeriodRepository periodRepository,
                              JournalRepository journalRepository, OutboxEventViewRepository outboxRepository) {
        this.accountRepository = accountRepository;
        this.periodRepository = periodRepository;
        this.journalRepository = journalRepository;
        this.outboxRepository = outboxRepository;
    }

    public List<Stat> stats() {
        YearMonth month = YearMonth.now();
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("GL accounts", accountRepository.count(), "bi-list-columns", "/accounts"));
        stats.add(new Stat("Open periods", periodRepository.countOpen(), "bi-calendar-range", "/periods"));
        stats.add(new Stat("Draft journals", journalRepository.countDrafts(), "bi-pencil-square", "/journals?status=DRAFT"));
        stats.add(new Stat("Posted this month", journalRepository.countPostedBetween(month.atDay(1), month.atEndOfMonth()),
                "bi-check2-square", "/journals?status=POSTED"));
        stats.add(new Stat("Events waiting", outboxRepository.countPending(), "bi-hourglass-split", "/events?status=PENDING"));
        stats.add(new Stat("Events failed", outboxRepository.countFailed(), "bi-x-octagon", "/events?status=FAILED"));
        return stats;
    }

    public List<Journal> recentJournals() {
        return journalRepository.findAll(Specs.<Journal>all(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"))).getContent();
    }

    public LocalDate today() {
        return LocalDate.now();
    }
}
