package com.rollingstone.turfclub.common.fees;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;

import jakarta.persistence.EntityManager;

/**
 * Fee schedule maintenance and lookup. Like reference data, the CORE service maintains every
 * module's fees; any other service sees and edits only the fees of its own module.
 * <pre>
 * fees.activeFee(entityId, "LICENCE_JOCKEY")   // module = this service's module code
 * </pre>
 */
@Service("fees")
@Transactional(readOnly = true)
public class FeeService {

    private final FeeScheduleRepository repository;
    private final TurfClubProperties properties;
    private final EntityManager entityManager;

    public FeeService(FeeScheduleRepository repository, TurfClubProperties properties, EntityManager entityManager) {
        this.repository = repository;
        this.properties = properties;
        this.entityManager = entityManager;
    }

    public boolean isCentralAdmin() {
        return RefDataService.CENTRAL_MODULE.equals(properties.getModule().getCode());
    }

    public List<FeeSchedule> visibleFees(String moduleFilter) {
        if (!isCentralAdmin()) {
            return repository.findByModule(properties.getModule().getCode());
        }
        if (moduleFilter == null || moduleFilter.isBlank()) {
            return repository.findAllWithEntity();
        }
        return repository.findByModule(moduleFilter);
    }

    public FeeSchedule get(Long id) {
        FeeSchedule fee = repository.findWithEntity(id).orElseThrow(() -> new NotFoundException("Fee " + id));
        if (!isCentralAdmin() && !properties.getModule().getCode().equals(fee.getModuleCode())) {
            throw new NotFoundException("Fee " + id);
        }
        return fee;
    }

    /** Active fee of THIS service's module for the given entity. */
    public Optional<FeeSchedule> activeFee(Long entityId, String feeCode) {
        return repository.findActive(entityId, properties.getModule().getCode(), feeCode);
    }

    @Transactional
    public FeeSchedule save(FeeForm form) {
        FeeSchedule fee = form.getId() == null ? new FeeSchedule() : get(form.getId());
        fee.assertVersion(form.getVersionNo());
        if (fee.isNew()) {
            fee.setEntity(entityManager.getReference(LegalEntityRef.class, form.getEntityId()));
            fee.setModuleCode(isCentralAdmin()
                    ? form.getModuleCode().trim().toUpperCase(Locale.ROOT)
                    : properties.getModule().getCode());
            fee.setFeeCode(form.getFeeCode());
        }
        fee.setDescription(form.getDescription() == null || form.getDescription().isBlank() ? null : form.getDescription().trim());
        fee.setCurrency(form.getCurrency());
        fee.setAmount(form.getAmount());
        fee.setActive(form.isActive());
        return repository.save(fee);
    }
}
