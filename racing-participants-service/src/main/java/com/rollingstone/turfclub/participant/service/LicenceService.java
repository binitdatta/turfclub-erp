package com.rollingstone.turfclub.participant.service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.participant.domain.LicenceStatus;
import com.rollingstone.turfclub.participant.domain.LicenceType;
import com.rollingstone.turfclub.participant.domain.ParticipantLicense;
import com.rollingstone.turfclub.participant.form.LicenceForm;
import com.rollingstone.turfclub.participant.repository.ParticipantLicenseRepository;

import jakarta.persistence.EntityManager;

/**
 * Participant licences (jockey / trainer / owner / official).
 * <ul>
 *   <li>(issuing authority, licence no) is unique; one ACTIVE licence of a type per party for any date.</li>
 *   <li>A new ACTIVE licence publishes LICENCE_FEE (fee PARTICIPANT / LICENCE_&lt;TYPE&gt;, reference LIC-&lt;id&gt;).</li>
 *   <li>Licences whose valid_to has passed become EXPIRED nightly (or via "Run expiry now").</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class LicenceService {

    private static final Logger log = LoggerFactory.getLogger(LicenceService.class);
    public static final String EVENT_LICENCE_FEE = "LICENCE_FEE";

    /** Grid filter; expiringDays limits to ACTIVE licences ending within that many days. */
    public record LicenceFilter(String q, String type, String status, String authority, Integer expiringDays) {
    }

    public record LicenceResult(ParticipantLicense licence, String feeMessage) {
    }

    private final ParticipantLicenseRepository repository;
    private final RefDataService ref;
    private final FeeService fees;
    private final LookupService lookups;
    private final AccountingEventPublisher publisher;
    private final EntityManager entityManager;
    private final TransactionTemplate transactionTemplate;
    private final int expiringDays;

    public LicenceService(ParticipantLicenseRepository repository, RefDataService ref, FeeService fees,
                          LookupService lookups, AccountingEventPublisher publisher, EntityManager entityManager,
                          PlatformTransactionManager transactionManager,
                          @Value("${turfclub.participants.expiring-days:30}") int expiringDays) {
        this.repository = repository;
        this.ref = ref;
        this.fees = fees;
        this.lookups = lookups;
        this.publisher = publisher;
        this.entityManager = entityManager;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.expiringDays = expiringDays;
    }

    public static LocalDate todayUtc() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    public int expiringDays() {
        return expiringDays;
    }

    // ------------------------------------------------------------------ queries

    public Page<ParticipantLicense> search(LicenceFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ParticipantLicense> export(LicenceFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public ParticipantLicense get(Long id) {
        return repository.findWithParty(id).orElseThrow(() -> new NotFoundException("Licence " + id));
    }

    public List<ParticipantLicense> ofParty(Long partyId) {
        return repository.findByParty(partyId);
    }

    /** The licence that makes the party eligible on the day, if any. */
    public Optional<ParticipantLicense> validLicence(Long partyId, LicenceType type, LocalDate day) {
        return repository.findValid(partyId, type.name(), day == null ? todayUtc() : day).stream().findFirst();
    }

    public List<PartyRef> licensees(List<LicenceType> types, String q, int limit) {
        return repository.findLicensees(types.stream().map(Enum::name).toList(), todayUtc(),
                q == null ? "" : q.trim(), PageRequest.of(0, Math.max(1, Math.min(limit, 50))));
    }

    // ------------------------------------------------------------------ changes

    @Transactional
    public LicenceResult save(LicenceForm form) {
        LicenceType type = LicenceType.parse(form.getLicenseType());
        if (!ref.isValidKey("ISSUING_AUTHORITY", form.getIssuingAuthority())) {
            throw new IllegalArgumentException("Unknown issuing authority " + form.getIssuingAuthority()
                    + " (Reference Data > ISSUING_AUTHORITY).");
        }
        ParticipantLicense licence;
        boolean created = form.getId() == null;
        if (created) {
            PartyRef party = entityManager.find(PartyRef.class, form.getPartyId());
            if (party == null) {
                throw new IllegalArgumentException("Party " + form.getPartyId() + " does not exist.");
            }
            if (!"ACTIVE".equals(party.getStatus())) {
                throw new IllegalArgumentException(party.getLabel() + " is " + party.getStatus() + ".");
            }
            if (type.isPersonOnly() && !"PERSON".equals(party.getPartyType())) {
                throw new IllegalArgumentException("A " + type.getLabel().toLowerCase() + " licence can only be held by a person.");
            }
            if (repository.existsByIssuingAuthorityAndLicenseNo(form.getIssuingAuthority(), form.getLicenseNo())) {
                throw new IllegalArgumentException("Licence " + form.getLicenseNo() + " of " + form.getIssuingAuthority() + " is already recorded.");
            }
            licence = new ParticipantLicense();
            licence.setParty(party);
            licence.setLicenseType(type.name());
            licence.setStatus(form.getValidTo().isBefore(todayUtc()) ? LicenceStatus.EXPIRED.name() : LicenceStatus.ACTIVE.name());
        } else {
            licence = get(form.getId());
            licence.assertVersion(form.getVersionNo());
            if (licence.statusEnum() == LicenceStatus.REVOKED || licence.statusEnum() == LicenceStatus.EXPIRED) {
                throw new IllegalStateException("A " + licence.getStatus() + " licence cannot be changed - record a renewal instead.");
            }
            if (repository.countOther(form.getIssuingAuthority(), form.getLicenseNo(), licence.getId()) > 0) {
                throw new IllegalArgumentException("Licence " + form.getLicenseNo() + " of " + form.getIssuingAuthority() + " is already recorded.");
            }
        }
        if (LicenceStatus.ACTIVE.name().equals(licence.getStatus())
                && repository.countActiveOverlapping(licence.getParty().getId(), type.name(), form.getValidFrom(),
                        form.getValidTo(), licence.getId()) > 0) {
            throw new IllegalArgumentException(licence.getParty().getLabel() + " already holds an active "
                    + type.getLabel().toLowerCase() + " licence for overlapping dates.");
        }
        licence.setLicenseNo(form.getLicenseNo());
        licence.setIssuingAuthority(form.getIssuingAuthority());
        licence.setValidFrom(form.getValidFrom());
        licence.setValidTo(form.getValidTo());
        ParticipantLicense saved = repository.saveAndFlush(licence);

        String feeMessage = null;
        if (created && LicenceStatus.ACTIVE.name().equals(saved.getStatus())) {
            feeMessage = publishLicenceFee(saved, type);
        }
        return new LicenceResult(saved, feeMessage);
    }

    private String publishLicenceFee(ParticipantLicense licence, LicenceType type) {
        LegalEntityRef entity = lookups.defaultEntity();
        FeeSchedule fee = fees.activeFee(entity.getId(), type.feeCode()).orElse(null);
        if (fee == null || fee.getAmount().signum() <= 0) {
            return "No active PARTICIPANT / " + type.feeCode() + " fee - no licence fee charged.";
        }
        String reference = "LIC-" + licence.getId();
        publisher.publish(entity.getId(), EVENT_LICENCE_FEE, reference, todayUtc(), fee.getCurrency(), fee.getAmount(),
                licence.getParty().getId(), type.getLabel() + " licence " + licence.getLicenseNo() + " - " + licence.getParty().getDisplayName());
        return "Licence fee " + fee.getAmount().toPlainString() + " " + fee.getCurrency() + " sent to the GL (" + reference + ").";
    }

    /** action = SUSPEND | REINSTATE | REVOKE */
    @Transactional
    public ParticipantLicense changeStatus(Long id, String action, Long expectedVersion) {
        ParticipantLicense licence = get(id);
        licence.assertVersion(expectedVersion);
        LicenceStatus current = licence.statusEnum();
        switch (action == null ? "" : action) {
            case "SUSPEND" -> {
                if (current != LicenceStatus.ACTIVE) {
                    throw new IllegalStateException("Only an ACTIVE licence can be suspended.");
                }
                licence.setStatus(LicenceStatus.SUSPENDED.name());
            }
            case "REINSTATE" -> {
                if (current != LicenceStatus.SUSPENDED) {
                    throw new IllegalStateException("Only a SUSPENDED licence can be reinstated.");
                }
                if (licence.getValidTo().isBefore(todayUtc())) {
                    throw new IllegalStateException("The licence ended on " + licence.getValidTo() + " - record a renewal instead.");
                }
                if (repository.countActiveOverlapping(licence.getParty().getId(), licence.getLicenseType(),
                        licence.getValidFrom(), licence.getValidTo(), licence.getId()) > 0) {
                    throw new IllegalStateException("Another active licence of this type overlaps - it cannot be reinstated.");
                }
                licence.setStatus(LicenceStatus.ACTIVE.name());
            }
            case "REVOKE" -> {
                if (current != LicenceStatus.ACTIVE && current != LicenceStatus.SUSPENDED) {
                    throw new IllegalStateException("Only an ACTIVE or SUSPENDED licence can be revoked.");
                }
                licence.setStatus(LicenceStatus.REVOKED.name());
            }
            default -> throw new IllegalArgumentException("Unknown action " + action);
        }
        return repository.save(licence);
    }

    /** Marks ACTIVE / SUSPENDED licences past valid_to as EXPIRED; returns how many changed. */
    @Transactional
    public int expireDue() {
        List<ParticipantLicense> due = repository.findDueForExpiry(todayUtc());
        for (ParticipantLicense licence : due) {
            licence.setStatus(LicenceStatus.EXPIRED.name());
        }
        repository.saveAll(due);
        return due.size();
    }

    /** NOT_SUPPORTED: no read-only class-level transaction around the job; the template opens a writable one. */
    @Scheduled(cron = "${turfclub.participants.expiry-cron:0 5 1 * * *}", zone = "UTC")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void nightlyExpiry() {
        ActorContext.runAs("system:licence-expiry", () -> {
            Integer count = transactionTemplate.execute(status -> expireDue());
            if (count != null && count > 0) {
                log.info("Licence expiry: {} licence(s) marked EXPIRED", count);
            }
        });
    }

    private Specification<ParticipantLicense> spec(LicenceFilter f) {
        Specification<ParticipantLicense> spec = Specs.<ParticipantLicense>all()
                .and(Specs.containsAny(f.q(), "licenseNo", "party.displayName", "party.externalRef"))
                .and(Specs.equal("licenseType", f.type()))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("issuingAuthority", f.authority()));
        if (f.expiringDays() != null) {
            LocalDate today = todayUtc();
            LocalDate until = today.plusDays(f.expiringDays());
            spec = spec.and((root, query, cb) -> cb.and(
                    cb.equal(root.get("status"), LicenceStatus.ACTIVE.name()),
                    cb.between(root.<LocalDate>get("validTo"), today, until)));
        }
        return spec;
    }
}
