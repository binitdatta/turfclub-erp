package com.rollingstone.turfclub.core.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.core.domain.PartyType;
import com.rollingstone.turfclub.core.repository.AuditEventRepository;
import com.rollingstone.turfclub.core.repository.BusinessCalendarRepository;
import com.rollingstone.turfclub.core.repository.BusinessExceptionRepository;
import com.rollingstone.turfclub.core.repository.EmployeeRepository;
import com.rollingstone.turfclub.core.repository.LegalEntityRepository;
import com.rollingstone.turfclub.core.repository.PartyRepository;
import com.rollingstone.turfclub.core.repository.VenueRepository;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    /** One stat tile on the portal page. */
    public record Stat(String label, long value, String icon) {
    }

    private final LegalEntityRepository legalEntityRepository;
    private final VenueRepository venueRepository;
    private final PartyRepository partyRepository;
    private final EmployeeRepository employeeRepository;
    private final BusinessCalendarRepository calendarRepository;
    private final AuditEventRepository auditRepository;
    private final BusinessExceptionRepository exceptionRepository;

    public DashboardService(LegalEntityRepository legalEntityRepository, VenueRepository venueRepository,
                            PartyRepository partyRepository, EmployeeRepository employeeRepository,
                            BusinessCalendarRepository calendarRepository, AuditEventRepository auditRepository,
                            BusinessExceptionRepository exceptionRepository) {
        this.legalEntityRepository = legalEntityRepository;
        this.venueRepository = venueRepository;
        this.partyRepository = partyRepository;
        this.employeeRepository = employeeRepository;
        this.calendarRepository = calendarRepository;
        this.auditRepository = auditRepository;
        this.exceptionRepository = exceptionRepository;
    }

    public List<Stat> stats() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Active legal entities", legalEntityRepository.countByActiveTrue(), "bi-buildings"));
        stats.add(new Stat("Venues", venueRepository.count(), "bi-geo-alt"));
        stats.add(new Stat("People", partyRepository.countByPartyType(PartyType.PERSON.name()), "bi-person"));
        stats.add(new Stat("Organisations", partyRepository.countByPartyType(PartyType.ORGANIZATION.name()), "bi-briefcase"));
        stats.add(new Stat("Current employees", employeeRepository.countCurrent(), "bi-person-badge"));
        stats.add(new Stat("Open days (next 30)", calendarRepository.countOpenBetween(today, today.plusDays(30)), "bi-calendar-check"));
        stats.add(new Stat("Audit events (24h)",
                auditRepository.countByEventTimeAfter(LocalDateTime.now(ZoneOffset.UTC).minusHours(24)), "bi-clock-history"));
        stats.add(new Stat("Open exceptions", exceptionRepository.countByResolvedAtIsNull(), "bi-exclamation-diamond"));
        return stats;
    }
}
