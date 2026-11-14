package com.rollingstone.turfclub.horse.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.domain.HorseStatus;
import com.rollingstone.turfclub.horse.form.OwnershipForm;
import com.rollingstone.turfclub.horse.form.OwnershipRowForm;
import com.rollingstone.turfclub.horse.repository.HorseOwnershipRepository;
import com.rollingstone.turfclub.horse.repository.HorseRepository;

import jakarta.persistence.EntityManager;

/**
 * Ownership structures. A structure is the complete set of shares from an effective date and must
 * total exactly 100 %. Saving one:
 * <ol>
 *   <li>locks the horse row (SELECT ... FOR UPDATE) so two clerks cannot interleave changes;</li>
 *   <li>refuses when a later structure already exists (change that one first);</li>
 *   <li>replaces a structure starting on the same date;</li>
 *   <li>closes the shares in force the day before the new date;</li>
 *   <li>inserts the new shares (open-ended).</li>
 * </ol>
 * Hibernate flushes inserts before updates and deletes, so each phase is flushed explicitly - the
 * database guard trigger sees exactly the rows the rule expects.
 */
@Service
@Transactional(readOnly = true)
public class OwnershipService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final HorseOwnershipRepository repository;
    private final HorseRepository horseRepository;
    private final EntityManager entityManager;

    public OwnershipService(HorseOwnershipRepository repository, HorseRepository horseRepository,
                            EntityManager entityManager) {
        this.repository = repository;
        this.horseRepository = horseRepository;
        this.entityManager = entityManager;
    }

    public List<HorseOwnership> inForce(Long horseId, LocalDate day) {
        return repository.findInForce(horseId, day);
    }

    public List<HorseOwnership> history(Long horseId) {
        return repository.findHistory(horseId);
    }

    /** Ownership register across all horses. currentOnly = shares in force today. */
    public Page<HorseOwnership> search(String q, Boolean currentOnly, Pageable pageable) {
        return repository.findAll(spec(q, currentOnly), pageable);
    }

    public List<HorseOwnership> export(String q, Boolean currentOnly, Sort sort) {
        return repository.findAll(spec(q, currentOnly), sort);
    }

    /** Entry form pre-filled with today's structure (or empty), effective today. */
    public OwnershipForm newForm(Horse horse) {
        OwnershipForm form = new OwnershipForm();
        form.setHorseVersionNo(horse.getVersionNo());
        form.setEffectiveFrom(HorseService.todayUtc());
        List<OwnershipRowForm> rows = new ArrayList<>();
        for (HorseOwnership o : repository.findInForce(horse.getId(), HorseService.todayUtc())) {
            rows.add(new OwnershipRowForm(o.getOwner().getId(), o.getOwnershipPct().stripTrailingZeros()));
        }
        form.setRows(rows);
        return form.padTo(Math.max(4, rows.size() + 2));
    }

    @Transactional
    public List<HorseOwnership> saveStructure(Long horseId, OwnershipForm form) {
        Horse horse = horseRepository.lockById(horseId).orElseThrow(() -> new NotFoundException("Horse " + horseId));
        horse.assertVersion(form.getHorseVersionNo());
        if (HorseStatus.DECEASED.name().equals(horse.getStatus())) {
            throw new IllegalStateException("Ownership of a deceased horse cannot be changed.");
        }
        LocalDate from = form.getEffectiveFrom();
        if (horse.getBirthDate() != null && from.isBefore(horse.getBirthDate())) {
            throw new IllegalArgumentException("The structure cannot start before the foaling date " + horse.getBirthDate() + ".");
        }
        List<OwnershipRowForm> rows = form.filledRows();
        BigDecimal total = form.getTotal();
        if (total.compareTo(HUNDRED) != 0) {
            throw new IllegalArgumentException("Shares total " + total.toPlainString() + " % - they must total exactly 100 %.");
        }
        List<PartyRef> owners = new ArrayList<>();
        for (OwnershipRowForm row : rows) {
            PartyRef owner = entityManager.find(PartyRef.class, row.getOwnerPartyId());
            if (owner == null) {
                throw new IllegalArgumentException("Owner " + row.getOwnerPartyId() + " does not exist.");
            }
            if (!"ACTIVE".equals(owner.getStatus())) {
                throw new IllegalArgumentException("Owner " + owner.getLabel() + " is " + owner.getStatus() + ".");
            }
            owners.add(owner);
        }
        if (repository.countStartingAfter(horseId, from) > 0) {
            throw new IllegalStateException("A later ownership structure already exists - change the most recent structure, "
                    + "or pick a date after it.");
        }

        // 1. replace a structure that starts on the same day
        List<HorseOwnership> sameDay = repository.findByHorseIdAndEffectiveFrom(horseId, from);
        if (!sameDay.isEmpty()) {
            repository.deleteAll(sameDay);
            repository.flush();
        }
        // 2. close the shares still in force on the new date
        for (HorseOwnership open : repository.findOpenBefore(horseId, from)) {
            open.setEffectiveTo(from.minusDays(1));
        }
        repository.flush();
        // 3. new shares
        List<HorseOwnership> created = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            HorseOwnership share = new HorseOwnership();
            share.setHorse(horse);
            share.setOwner(owners.get(i));
            share.setOwnershipPct(rows.get(i).getOwnershipPct());
            share.setEffectiveFrom(from);
            created.add(repository.save(share));
        }
        repository.flush();
        return created;
    }

    private Specification<HorseOwnership> spec(String q, Boolean currentOnly) {
        Specification<HorseOwnership> spec = Specs.<HorseOwnership>all()
                .and(Specs.containsAny(q, "horse.registeredName", "horse.registrationNo", "owner.displayName", "owner.externalRef"));
        if (Boolean.TRUE.equals(currentOnly)) {
            LocalDate today = HorseService.todayUtc();
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.lessThanOrEqualTo(root.<LocalDate>get("effectiveFrom"), today),
                    cb.or(cb.isNull(root.get("effectiveTo")), cb.greaterThanOrEqualTo(root.<LocalDate>get("effectiveTo"), today))));
        }
        return spec;
    }
}
