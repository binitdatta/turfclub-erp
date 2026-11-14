package com.rollingstone.turfclub.participant.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.participant.domain.LicenceStatus;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.domain.ParticipantLicense;
import com.rollingstone.turfclub.participant.repository.HorseTrainerAssignmentRepository;
import com.rollingstone.turfclub.participant.repository.JockeyContractRepository;
import com.rollingstone.turfclub.participant.repository.ParticipantLicenseRepository;
import com.rollingstone.turfclub.participant.service.LicenceService.LicenceFilter;

@Service
@Transactional(readOnly = true)
public class ParticipantDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final ParticipantLicenseRepository licenceRepository;
    private final HorseTrainerAssignmentRepository assignmentRepository;
    private final JockeyContractRepository contractRepository;
    private final LicenceService licenceService;

    public ParticipantDashboardService(ParticipantLicenseRepository licenceRepository,
                                       HorseTrainerAssignmentRepository assignmentRepository,
                                       JockeyContractRepository contractRepository, LicenceService licenceService) {
        this.licenceRepository = licenceRepository;
        this.assignmentRepository = assignmentRepository;
        this.contractRepository = contractRepository;
        this.licenceService = licenceService;
    }

    public List<Stat> stats() {
        LocalDate today = LicenceService.todayUtc();
        List<Stat> stats = new ArrayList<>();
        for (LicenceType type : LicenceType.values()) {
            stats.add(new Stat("Licensed " + type.getPlural().toLowerCase(), licenceRepository.countValid(type.name(), today),
                    type.getIcon(), type.getPath()));
        }
        stats.add(new Stat("Expiring " + licenceService.expiringDays() + " days",
                licenceRepository.countExpiring(today, today.plusDays(licenceService.expiringDays())), "bi-calendar-x", "/expiring-licences"));
        stats.add(new Stat("Suspended", licenceRepository.countByStatus(LicenceStatus.SUSPENDED.name()), "bi-pause-circle", "/licences?status=SUSPENDED"));
        stats.add(new Stat("Horses in training", assignmentRepository.countCurrent(today), "bi-award", "/trainer-assignments"));
        stats.add(new Stat("Current jockey contracts", contractRepository.countCurrent(today), "bi-file-earmark-text", "/jockey-contracts"));
        return stats;
    }

    public List<ParticipantLicense> expiringSoon() {
        return licenceService.search(new LicenceFilter(null, null, null, null, licenceService.expiringDays()),
                PageRequest.of(0, 10, Sort.by("validTo"))).getContent();
    }
}
