package com.rollingstone.turfclub.gl.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.gl.domain.FiscalPeriod;
import com.rollingstone.turfclub.gl.domain.PeriodStatus;
import com.rollingstone.turfclub.gl.form.PeriodForm;
import com.rollingstone.turfclub.gl.repository.FiscalPeriodRepository;
import com.rollingstone.turfclub.gl.repository.JournalRepository;

import jakarta.persistence.EntityManager;

/**
 * Fiscal periods: OPEN -> SOFT_CLOSED (sub-ledger cut-off, reopenable) -> CLOSED (final; TC_ADMIN may reopen).
 * Overlaps are rejected by the database trigger.
 */
@Service
@Transactional(readOnly = true)
public class PeriodService {

    private final FiscalPeriodRepository repository;
    private final JournalRepository journalRepository;
    private final EntityManager entityManager;

    public PeriodService(FiscalPeriodRepository repository, JournalRepository journalRepository, EntityManager entityManager) {
        this.repository = repository;
        this.journalRepository = journalRepository;
        this.entityManager = entityManager;
    }

    public List<FiscalPeriod> periodsOf(Long entityId) {
        return entityId == null ? List.of() : repository.findByEntity(entityId);
    }

    public FiscalPeriod get(Long id) {
        return repository.findWithEntity(id).orElseThrow(() -> new NotFoundException("Fiscal period " + id));
    }

    public FiscalPeriod covering(Long entityId, LocalDate date) {
        return repository.findCovering(entityId, date).orElseThrow(() ->
                new IllegalArgumentException("No fiscal period covers " + date + " for this legal entity."));
    }

    public long journalCount(Long periodId) {
        return journalRepository.countInPeriod(periodId);
    }

    @Transactional
    public FiscalPeriod save(PeriodForm form) {
        FiscalPeriod period = form.getId() == null ? new FiscalPeriod() : get(form.getId());
        period.assertVersion(form.getVersionNo());
        if (period.isNew()) {
            period.setEntity(entityManager.getReference(LegalEntityRef.class, form.getEntityId()));
        } else {
            boolean datesChanged = !period.getStartDate().equals(form.getStartDate()) || !period.getEndDate().equals(form.getEndDate());
            if (datesChanged && journalRepository.countInPeriod(period.getId()) > 0) {
                throw new IllegalArgumentException("The period already has journals; its dates cannot change.");
            }
        }
        period.setPeriodCode(form.getPeriodCode());
        period.setStartDate(form.getStartDate());
        period.setEndDate(form.getEndDate());
        return repository.save(period);
    }

    @Transactional
    public FiscalPeriod changeStatus(Long id, PeriodStatus target, boolean admin) {
        FiscalPeriod period = get(id);
        PeriodStatus current = PeriodStatus.valueOf(period.getStatus());
        if (current == target) {
            return period;
        }
        if (target == PeriodStatus.CLOSED && journalRepository.countDraftsInPeriod(id) > 0) {
            throw new IllegalStateException("Post or delete the DRAFT journals of " + period.getPeriodCode() + " before closing it.");
        }
        if (current == PeriodStatus.CLOSED && !admin) {
            throw new IllegalStateException("Only a Turf Club administrator (TC_ADMIN) can reopen a CLOSED period.");
        }
        period.setStatus(target);
        return repository.save(period);
    }

    /** Creates the missing monthly periods of a calendar year (code yyyy-MM). */
    @Transactional
    public int generateYear(Long entityId, int year) {
        LegalEntityRef entity = entityManager.getReference(LegalEntityRef.class, entityId);
        int created = 0;
        for (int month = 1; month <= 12; month++) {
            YearMonth ym = YearMonth.of(year, month);
            if (repository.findCovering(entityId, ym.atDay(1)).isPresent()
                    || repository.findCovering(entityId, ym.atEndOfMonth()).isPresent()) {
                continue;
            }
            FiscalPeriod period = new FiscalPeriod();
            period.setEntity(entity);
            period.setPeriodCode(ym.toString());
            period.setStartDate(ym.atDay(1));
            period.setEndDate(ym.atEndOfMonth());
            repository.saveAndFlush(period);
            created++;
        }
        return created;
    }
}
