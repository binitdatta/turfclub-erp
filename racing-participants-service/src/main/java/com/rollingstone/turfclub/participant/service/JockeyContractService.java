package com.rollingstone.turfclub.participant.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.participant.domain.JockeyContract;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.form.ContractForm;
import com.rollingstone.turfclub.participant.repository.JockeyContractRepository;

import jakarta.persistence.EntityManager;

/**
 * Jockey contracts (retainers). The jockey needs a valid JOCKEY licence on the start date; one
 * contract per jockey and legal entity at a time. A base fee above zero is accrued to the GL when
 * the contract is created: JOCKEY_CONTRACT_FEE, reference JCT-&lt;id&gt;, Dr jockey fees expense /
 * Cr accounts payable (posting rule PARTICIPANT / JOCKEY_CONTRACT_FEE).
 */
@Service
@Transactional(readOnly = true)
public class JockeyContractService {

    public static final String EVENT_CONTRACT_FEE = "JOCKEY_CONTRACT_FEE";

    public record ContractFilter(String q, Long entityId, Boolean current) {
    }

    public record ContractResult(JockeyContract contract, String feeMessage) {
    }

    private final JockeyContractRepository repository;
    private final LicenceService licenceService;
    private final RefDataService ref;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;

    public JockeyContractService(JockeyContractRepository repository, LicenceService licenceService, RefDataService ref,
                                 AccountingEventPublisher publisher, EntityManager entityManager) {
        this.repository = repository;
        this.licenceService = licenceService;
        this.ref = ref;
        this.publisher = publisher;
        this.entityManager = entityManager;
    }

    public Page<JockeyContract> search(ContractFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<JockeyContract> export(ContractFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public JockeyContract get(Long id) {
        return repository.findWithRelations(id).orElseThrow(() -> new NotFoundException("Jockey contract " + id));
    }

    public List<JockeyContract> ofJockey(Long jockeyId) {
        return repository.findByJockey(jockeyId);
    }

    @Transactional
    public ContractResult create(ContractForm form) {
        PartyRef jockey = entityManager.find(PartyRef.class, form.getJockeyPartyId());
        if (jockey == null) {
            throw new IllegalArgumentException("Jockey " + form.getJockeyPartyId() + " does not exist.");
        }
        LegalEntityRef entity = entityManager.find(LegalEntityRef.class, form.getEntityId());
        if (entity == null || !Boolean.TRUE.equals(entity.getActive())) {
            throw new IllegalArgumentException("Select an active legal entity.");
        }
        if (!ref.isValidKey("CURRENCY", form.getCurrency())) {
            throw new IllegalArgumentException("Unknown currency " + form.getCurrency() + ".");
        }
        if (licenceService.validLicence(jockey.getId(), LicenceType.JOCKEY, form.getStartDate()).isEmpty()) {
            throw new IllegalArgumentException(jockey.getLabel() + " holds no valid JOCKEY licence on " + form.getStartDate() + ".");
        }
        LocalDate to = form.getEndDate() == null ? LocalDate.of(9999, 12, 31) : form.getEndDate();
        if (repository.countOverlapping(jockey.getId(), entity.getId(), form.getStartDate(), to, null) > 0) {
            throw new IllegalArgumentException(jockey.getLabel() + " already has a contract with " + entity.getCode()
                    + " for overlapping dates - end it first.");
        }
        JockeyContract contract = new JockeyContract();
        contract.setJockey(jockey);
        contract.setEntity(entity);
        contract.setStartDate(form.getStartDate());
        contract.setEndDate(form.getEndDate());
        contract.setBaseFee(form.getBaseFee());
        contract.setCurrency(form.getCurrency());
        JockeyContract saved = repository.saveAndFlush(contract);

        String feeMessage = null;
        if (saved.getBaseFee().signum() > 0) {
            publisher.publish(entity.getId(), EVENT_CONTRACT_FEE, saved.getReference(), LicenceService.todayUtc(),
                    saved.getCurrency(), saved.getBaseFee(), jockey.getId(),
                    "Jockey contract " + saved.getReference() + " - " + jockey.getDisplayName());
            feeMessage = "Base fee " + saved.getBaseFee().toPlainString() + " " + saved.getCurrency()
                    + " accrued to the GL (" + saved.getReference() + ").";
        }
        return new ContractResult(saved, feeMessage);
    }

    /** Ends (or shortens) a contract. */
    @Transactional
    public JockeyContract end(Long id, LocalDate endDate, Long expectedVersion) {
        JockeyContract contract = get(id);
        contract.assertVersion(expectedVersion);
        LocalDate end = endDate == null ? LicenceService.todayUtc() : endDate;
        if (end.isBefore(contract.getStartDate())) {
            throw new IllegalArgumentException("End date " + end + " is before the start date " + contract.getStartDate() + ".");
        }
        contract.setEndDate(end);
        return repository.save(contract);
    }

    private Specification<JockeyContract> spec(ContractFilter f) {
        Specification<JockeyContract> spec = Specs.<JockeyContract>all()
                .and(Specs.containsAny(f.q(), "jockey.displayName", "jockey.externalRef"))
                .and(Specs.equal("entity.id", f.entityId()));
        if (Boolean.TRUE.equals(f.current())) {
            LocalDate today = LicenceService.todayUtc();
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.lessThanOrEqualTo(root.<LocalDate>get("startDate"), today),
                    cb.or(cb.isNull(root.get("endDate")), cb.greaterThanOrEqualTo(root.<LocalDate>get("endDate"), today))));
        }
        return spec;
    }
}
