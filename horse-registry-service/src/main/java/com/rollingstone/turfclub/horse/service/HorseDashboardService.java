package com.rollingstone.turfclub.horse.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseStatus;
import com.rollingstone.turfclub.horse.repository.HorseDocumentRepository;
import com.rollingstone.turfclub.horse.repository.HorseMedicalRecordRepository;
import com.rollingstone.turfclub.horse.repository.HorseRepository;

@Service
@Transactional(readOnly = true)
public class HorseDashboardService {

    public record Stat(String label, long value, String icon, String link) {
    }

    private final HorseRepository horseRepository;
    private final HorseDocumentRepository documentRepository;
    private final HorseMedicalRecordRepository medicalRepository;

    public HorseDashboardService(HorseRepository horseRepository, HorseDocumentRepository documentRepository,
                                 HorseMedicalRecordRepository medicalRepository) {
        this.horseRepository = horseRepository;
        this.documentRepository = documentRepository;
        this.medicalRepository = medicalRepository;
    }

    public List<Stat> stats() {
        LocalDate today = HorseService.todayUtc();
        List<Stat> stats = new ArrayList<>();
        stats.add(new Stat("Registered horses", horseRepository.count(), "bi-award", "/horses"));
        stats.add(new Stat("Active", horseRepository.countByStatus(HorseStatus.ACTIVE.name()), "bi-check2-circle", "/horses?status=ACTIVE"));
        stats.add(new Stat("Pending activation", horseRepository.countByStatus(HorseStatus.PENDING.name()), "bi-hourglass-split", "/horses?status=PENDING"));
        stats.add(new Stat("Medically withdrawn", medicalRepository.horsesWithdrawnAt(HorseService.nowUtc()).size(), "bi-bandaid", "/horses?withdrawn=true"));
        stats.add(new Stat("Docs expiring 30 days", documentRepository.countExpiringBetween(today, today.plusDays(30)), "bi-calendar-x", "/documents?expiry=30"));
        stats.add(new Stat("Docs expired", documentRepository.countExpired(today), "bi-file-earmark-x", "/documents?expiry=EXPIRED"));
        return stats;
    }

    public List<Horse> recentHorses() {
        return horseRepository.findAll(Specs.<Horse>all(), PageRequest.of(0, 8, Sort.by(Sort.Direction.DESC, "id"))).getContent();
    }
}
