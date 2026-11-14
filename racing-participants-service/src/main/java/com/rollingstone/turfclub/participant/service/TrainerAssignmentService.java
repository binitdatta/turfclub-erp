package com.rollingstone.turfclub.participant.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.HorseRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.participant.domain.HorseTrainerAssignment;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.form.AssignmentForm;
import com.rollingstone.turfclub.participant.repository.HorseTrainerAssignmentRepository;

import jakarta.persistence.EntityManager;

/**
 * Trainer assignments: one trainer per horse at a time. Assigning a new trainer ends the current
 * assignment the day before (a "change of trainer"). The horse row is locked with
 * SELECT ... FOR UPDATE so two changes for the same horse are serialised; the overlap trigger
 * (25_stage3.sql) is the last line of defence.
 */
@Service
@Transactional(readOnly = true)
public class TrainerAssignmentService {

    public record AssignResult(HorseTrainerAssignment assignment, HorseTrainerAssignment ended) {
    }

    private final HorseTrainerAssignmentRepository repository;
    private final LicenceService licenceService;
    private final EntityManager entityManager;

    public TrainerAssignmentService(HorseTrainerAssignmentRepository repository, LicenceService licenceService,
                                    EntityManager entityManager) {
        this.repository = repository;
        this.licenceService = licenceService;
        this.entityManager = entityManager;
    }

    public Page<HorseTrainerAssignment> search(String q, Boolean current, Pageable pageable) {
        return repository.findAll(spec(q, current), pageable);
    }

    public List<HorseTrainerAssignment> export(String q, Boolean current, Sort sort) {
        return repository.findAll(spec(q, current), sort);
    }

    public HorseTrainerAssignment get(Long id) {
        return repository.findWithRelations(id).orElseThrow(() -> new NotFoundException("Trainer assignment " + id));
    }

    public Optional<HorseTrainerAssignment> current(Long horseId, LocalDate day) {
        return repository.findCurrent(horseId, day == null ? LicenceService.todayUtc() : day).stream().findFirst();
    }

    public List<HorseTrainerAssignment> history(Long horseId) {
        return repository.findHistory(horseId);
    }

    public List<HorseTrainerAssignment> horsesOf(Long trainerId) {
        return repository.findCurrentByTrainer(trainerId, LicenceService.todayUtc());
    }

    @Transactional
    public AssignResult assign(AssignmentForm form) {
        lockHorse(form.getHorseId());
        HorseRef horse = entityManager.find(HorseRef.class, form.getHorseId());
        if (horse == null) {
            throw new IllegalArgumentException("Horse " + form.getHorseId() + " does not exist.");
        }
        if ("DECEASED".equals(horse.getStatus()) || "RETIRED".equals(horse.getStatus())) {
            throw new IllegalStateException(horse.getLabel() + " is " + horse.getStatus() + " - no trainer can be assigned.");
        }
        PartyRef trainer = entityManager.find(PartyRef.class, form.getTrainerPartyId());
        if (trainer == null) {
            throw new IllegalArgumentException("Trainer " + form.getTrainerPartyId() + " does not exist.");
        }
        LocalDate start = form.getStartDate();
        if (licenceService.validLicence(trainer.getId(), LicenceType.TRAINER, start).isEmpty()) {
            throw new IllegalArgumentException(trainer.getLabel() + " holds no valid TRAINER licence on " + start + ".");
        }
        if (repository.countStartingOnOrAfter(horse.getId(), start) > 0) {
            throw new IllegalStateException(horse.getLabel() + " has an assignment starting on or after " + start
                    + " - end or correct it first.");
        }
        HorseTrainerAssignment ended = null;
        for (HorseTrainerAssignment open : repository.findCurrent(horse.getId(), start)) {
            if (open.getTrainer().getId().equals(trainer.getId())) {
                throw new IllegalStateException(trainer.getLabel() + " already trains " + horse.getLabel() + ".");
            }
            open.setEndDate(start.minusDays(1));
            ended = open;
        }
        repository.flush();   // end the old assignment before inserting the new one (overlap trigger)

        HorseTrainerAssignment assignment = new HorseTrainerAssignment();
        assignment.setHorse(horse);
        assignment.setTrainer(trainer);
        assignment.setStartDate(start);
        assignment.setEndDate(form.getEndDate());
        return new AssignResult(repository.saveAndFlush(assignment), ended);
    }

    @Transactional
    public HorseTrainerAssignment end(Long id, LocalDate endDate, Long expectedVersion) {
        HorseTrainerAssignment assignment = get(id);
        assignment.assertVersion(expectedVersion);
        lockHorse(assignment.getHorse().getId());
        LocalDate end = endDate == null ? LicenceService.todayUtc() : endDate;
        if (end.isBefore(assignment.getStartDate())) {
            throw new IllegalArgumentException("End date " + end + " is before the start date " + assignment.getStartDate() + ".");
        }
        if (assignment.getEndDate() != null && end.isAfter(assignment.getEndDate())) {
            throw new IllegalArgumentException("The assignment already ends on " + assignment.getEndDate() + ".");
        }
        assignment.setEndDate(end);
        return repository.save(assignment);
    }

    /** SELECT ... FOR UPDATE on horse_registry.horse - serialises trainer changes per horse. */
    private void lockHorse(Long horseId) {
        List<?> rows = entityManager.createNativeQuery("SELECT id FROM horse_registry.horse WHERE id = ?1 FOR UPDATE")
                .setParameter(1, horseId)
                .getResultList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Horse " + horseId + " does not exist.");
        }
    }

    private Specification<HorseTrainerAssignment> spec(String q, Boolean current) {
        Specification<HorseTrainerAssignment> spec = Specs.<HorseTrainerAssignment>all()
                .and(Specs.containsAny(q, "horse.registeredName", "horse.registrationNo", "trainer.displayName"));
        if (Boolean.TRUE.equals(current)) {
            LocalDate today = LicenceService.todayUtc();
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.lessThanOrEqualTo(root.<LocalDate>get("startDate"), today),
                    cb.or(cb.isNull(root.get("endDate")), cb.greaterThanOrEqualTo(root.<LocalDate>get("endDate"), today))));
        }
        return spec;
    }
}
