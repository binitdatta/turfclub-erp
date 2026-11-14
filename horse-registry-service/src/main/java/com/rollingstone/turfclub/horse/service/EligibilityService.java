package com.rollingstone.turfclub.horse.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.repository.HorseMedicalRecordRepository;
import com.rollingstone.turfclub.horse.repository.HorseOwnershipRepository;

/**
 * Can the horse race on a given day? Used by the horse screen and by race entry (Stage 4) through
 * GET /api/v1/horses/{id}/eligibility?date=.
 */
@Service
@Transactional(readOnly = true)
public class EligibilityService {

    public record Eligibility(boolean eligible, LocalDate date, String status, BigDecimal ownershipTotal,
                              LocalDateTime withdrawnUntil, List<String> reasons) {
    }

    private final HorseService horseService;
    private final HorseOwnershipRepository ownershipRepository;
    private final HorseMedicalRecordRepository medicalRepository;

    public EligibilityService(HorseService horseService, HorseOwnershipRepository ownershipRepository,
                              HorseMedicalRecordRepository medicalRepository) {
        this.horseService = horseService;
        this.ownershipRepository = ownershipRepository;
        this.medicalRepository = medicalRepository;
    }

    public Eligibility check(Long horseId, LocalDate date) {
        LocalDate day = date == null ? HorseService.todayUtc() : date;
        Horse horse = horseService.get(horseId);
        List<String> reasons = new ArrayList<>();
        if (!horse.isActive()) {
            reasons.add("Horse is " + horse.getStatus());
        }
        List<HorseOwnership> owners = ownershipRepository.findInForce(horseId, day);
        BigDecimal total = horseService.ownershipTotal(owners);
        if (total.compareTo(new BigDecimal("100")) != 0) {
            reasons.add("Ownership on " + day + " totals " + total.stripTrailingZeros().toPlainString() + " %");
        }
        // withdrawn if any withdrawal is still running at the start of the race day
        LocalDateTime withdrawn = medicalRepository.withdrawnUntil(horseId, day.atStartOfDay());
        if (withdrawn != null) {
            reasons.add("Medical withdrawal until " + withdrawn);
        }
        return new Eligibility(reasons.isEmpty(), day, horse.getStatus(), total, withdrawn, reasons);
    }
}
