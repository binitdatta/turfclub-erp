package com.rollingstone.turfclub.horse.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseMedicalRecord;
import com.rollingstone.turfclub.horse.form.MedicalRecordForm;
import com.rollingstone.turfclub.horse.repository.HorseMedicalRecordRepository;
import com.rollingstone.turfclub.horse.repository.HorseRepository;

import jakarta.persistence.EntityManager;

/** Medical records (vaccinations, injuries, drug tests ...) with optional race withdrawal. */
@Service
@Transactional(readOnly = true)
public class MedicalService {

    /** Grid filter: withdrawn = true lists records whose withdrawal is still running. */
    public record MedicalFilter(String q, String recordType, Boolean withdrawn, LocalDate from, LocalDate to) {
    }

    private final HorseMedicalRecordRepository repository;
    private final HorseRepository horseRepository;
    private final RefDataService ref;
    private final EntityManager entityManager;

    public MedicalService(HorseMedicalRecordRepository repository, HorseRepository horseRepository,
                          RefDataService ref, EntityManager entityManager) {
        this.repository = repository;
        this.horseRepository = horseRepository;
        this.ref = ref;
        this.entityManager = entityManager;
    }

    public List<HorseMedicalRecord> ofHorse(Long horseId) {
        return repository.findByHorse(horseId);
    }

    public Page<HorseMedicalRecord> search(MedicalFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<HorseMedicalRecord> export(MedicalFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public HorseMedicalRecord get(Long horseId, Long recordId) {
        HorseMedicalRecord record = repository.findWithRelations(recordId)
                .orElseThrow(() -> new NotFoundException("Medical record " + recordId));
        if (!record.getHorse().getId().equals(horseId)) {
            throw new NotFoundException("Medical record " + recordId);
        }
        return record;
    }

    @Transactional
    public HorseMedicalRecord save(Long horseId, MedicalRecordForm form) {
        Horse horse = horseRepository.findById(horseId).orElseThrow(() -> new NotFoundException("Horse " + horseId));
        HorseMedicalRecord record = form.getId() == null ? new HorseMedicalRecord() : get(horseId, form.getId());
        record.assertVersion(form.getVersionNo());
        if (!ref.isValidKey("MEDICAL_RECORD_TYPE", form.getRecordType())) {
            throw new IllegalArgumentException("Unknown record type " + form.getRecordType() + ".");
        }
        if (horse.getBirthDate() != null && form.getRecordedOn().isBefore(horse.getBirthDate())) {
            throw new IllegalArgumentException("Recorded date is before the foaling date " + horse.getBirthDate() + ".");
        }
        PartyRef vet = null;
        if (form.getVeterinarianPartyId() != null) {
            vet = entityManager.find(PartyRef.class, form.getVeterinarianPartyId());
            if (vet == null || !"PERSON".equals(vet.getPartyType())) {
                throw new IllegalArgumentException("The veterinarian must be an existing person.");
            }
        }
        if (record.isNew()) {
            record.setHorse(horse);
        }
        record.setRecordType(form.getRecordType());
        record.setVeterinarian(vet);
        record.setRecordedOn(form.getRecordedOn());
        record.setNotes(form.getNotes() == null || form.getNotes().isBlank() ? null : form.getNotes().trim());
        record.setWithdrawalUntil(form.getWithdrawalUntil());
        return repository.save(record);
    }

    /** Ends a running withdrawal now (vet clearance). */
    @Transactional
    public HorseMedicalRecord clearWithdrawal(Long horseId, Long recordId, Long expectedVersion) {
        HorseMedicalRecord record = get(horseId, recordId);
        record.assertVersion(expectedVersion);
        LocalDateTime now = HorseService.nowUtc();
        if (!record.isWithdrawnAt(now)) {
            throw new IllegalStateException("This record has no running withdrawal.");
        }
        record.setWithdrawalUntil(now.withNano(0));
        return repository.save(record);
    }

    private Specification<HorseMedicalRecord> spec(MedicalFilter f) {
        Specification<HorseMedicalRecord> spec = Specs.<HorseMedicalRecord>all()
                .and(Specs.containsAny(f.q(), "horse.registeredName", "horse.registrationNo"))
                .and(Specs.equal("recordType", f.recordType()))
                .and(Specs.dateFrom("recordedOn", f.from()))
                .and(Specs.dateTo("recordedOn", f.to()));
        if (Boolean.TRUE.equals(f.withdrawn())) {
            LocalDateTime now = HorseService.nowUtc();
            spec = spec.and((root, query, cb) -> cb.greaterThan(root.<LocalDateTime>get("withdrawalUntil"), now));
        }
        return spec;
    }
}
