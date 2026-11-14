package com.rollingstone.turfclub.horse.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.fees.FeeSchedule;
import com.rollingstone.turfclub.common.fees.FeeService;
import com.rollingstone.turfclub.common.integration.AccountingEventPublisher;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.lookup.LookupService;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.horse.domain.Horse;
import com.rollingstone.turfclub.horse.domain.HorseOwnership;
import com.rollingstone.turfclub.horse.domain.HorseSex;
import com.rollingstone.turfclub.horse.domain.HorseStatus;
import com.rollingstone.turfclub.horse.form.HorseForm;
import com.rollingstone.turfclub.horse.repository.HorseMedicalRecordRepository;
import com.rollingstone.turfclub.horse.repository.HorseOwnershipRepository;
import com.rollingstone.turfclub.horse.repository.HorseRepository;

/**
 * Horse registration and lifecycle.
 * <ul>
 *   <li>Pedigree: the sire is an entire male (HORSE / COLT), the dam a MARE / FILLY, both foaled
 *       before the horse, and a horse can never be its own ancestor.</li>
 *   <li>Status: see {@link HorseStatus}. Becoming ACTIVE needs ownership totalling 100 % today.</li>
 *   <li>The first activation (PENDING -> ACTIVE) publishes HORSE_REGISTRATION_FEE in the same
 *       transaction (fee HORSE / REGISTRATION_FEE, party = the main owner, reference HREG-&lt;reg no&gt;).</li>
 * </ul>
 */
@Service
@Transactional(readOnly = true)
public class HorseService {

    public static final String EVENT_REGISTRATION_FEE = "HORSE_REGISTRATION_FEE";
    public static final String FEE_REGISTRATION = "REGISTRATION_FEE";

    /** Outcome of a status change, for the flash message. */
    public record StatusChange(Horse horse, HorseStatus from, HorseStatus to, String feeMessage) {
    }

    private final HorseRepository repository;
    private final HorseOwnershipRepository ownershipRepository;
    private final HorseMedicalRecordRepository medicalRepository;
    private final RefDataService ref;
    private final FeeService fees;
    private final LookupService lookups;
    private final AccountingEventPublisher publisher;

    public HorseService(HorseRepository repository, HorseOwnershipRepository ownershipRepository,
                        HorseMedicalRecordRepository medicalRepository, RefDataService ref, FeeService fees,
                        LookupService lookups, AccountingEventPublisher publisher) {
        this.repository = repository;
        this.ownershipRepository = ownershipRepository;
        this.medicalRepository = medicalRepository;
        this.ref = ref;
        this.fees = fees;
        this.lookups = lookups;
        this.publisher = publisher;
    }

    public static LocalDateTime nowUtc() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    public static LocalDate todayUtc() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    // ------------------------------------------------------------------ queries

    public Page<Horse> search(HorseFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<Horse> export(HorseFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public Horse get(Long id) {
        return repository.findWithParents(id).orElseThrow(() -> new NotFoundException("Horse " + id));
    }

    public List<Horse> offspring(Long id) {
        return repository.findOffspring(id);
    }

    /** Ids of horses under a medical withdrawal right now (grid flag). */
    public Set<Long> withdrawnNow() {
        return new HashSet<>(medicalRepository.horsesWithdrawnAt(nowUtc()));
    }

    public LocalDateTime withdrawnUntil(Long horseId) {
        return medicalRepository.withdrawnUntil(horseId, nowUtc());
    }

    public List<HorseOwnership> currentOwners(Long horseId) {
        return ownershipRepository.findInForce(horseId, todayUtc());
    }

    public BigDecimal ownershipTotal(List<HorseOwnership> rows) {
        return rows.stream().map(HorseOwnership::getOwnershipPct).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** One box of the pedigree chart (plain values - safe to render after the transaction). */
    public record PedigreeNode(Long id, String name, String registrationNo, String sex, LocalDate birthDate,
                               String color, String status) {
        public boolean male() {
            return "HORSE".equals(sex) || "COLT".equals(sex) || "GELDING".equals(sex);
        }
    }

    /**
     * Four generations as a binary heap: index 0 = the horse, 1/2 = sire/dam, 3..6 grandparents,
     * 7..14 great-grandparents (children of node i are 2i+1 = sire and 2i+2 = dam). Unknown = null.
     */
    public List<PedigreeNode> pedigree(Long id) {
        Horse[] tree = new Horse[15];
        tree[0] = get(id);
        for (int i = 0; i < 7; i++) {
            if (tree[i] != null) {
                Horse h = repository.findWithParents(tree[i].getId()).orElse(null);
                tree[2 * i + 1] = h == null ? null : h.getSire();
                tree[2 * i + 2] = h == null ? null : h.getDam();
            }
        }
        List<PedigreeNode> nodes = new java.util.ArrayList<>();
        for (Horse h : tree) {
            nodes.add(h == null ? null : new PedigreeNode(h.getId(), h.getRegisteredName(), h.getRegistrationNo(),
                    h.getSex(), h.getBirthDate(), h.getColor(), h.getStatus()));
        }
        return nodes;
    }

    // ------------------------------------------------------------------ registration

    @Transactional
    public Horse save(HorseForm form) {
        Horse horse = form.getId() == null ? new Horse() : get(form.getId());
        horse.assertVersion(form.getVersionNo());
        if (HorseStatus.DECEASED.name().equals(horse.getStatus())) {
            throw new IllegalStateException("A deceased horse's record can no longer be changed.");
        }
        boolean duplicate = horse.isNew()
                ? repository.existsByRegistrationNo(form.getRegistrationNo())
                : repository.existsByRegistrationNoAndIdNot(form.getRegistrationNo(), horse.getId());
        if (duplicate) {
            throw new IllegalArgumentException("Registration number " + form.getRegistrationNo() + " is already used by another horse.");
        }
        requireRef("HORSE_BREED", form.getBreed(), "breed");
        if (form.getColor() != null) {
            requireRef("HORSE_COLOR", form.getColor(), "colour");
        }
        if (form.getCountryOfBirth() != null) {
            requireRef("COUNTRY", form.getCountryOfBirth(), "country");
        }
        HorseSex sex;
        try {
            sex = HorseSex.valueOf(form.getSex());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unknown sex " + form.getSex());
        }
        if (!horse.isNew()) {
            checkSexChangeAllowed(horse, sex);
            checkBirthDateAgainstOffspring(horse, form.getBirthDate());
        }
        Horse sire = parent(form.getSireId(), horse, "Sire");
        Horse dam = parent(form.getDamId(), horse, "Dam");
        if (sire != null && !sire.sexEnum().isMaleEntire()) {
            throw new IllegalArgumentException("Sire " + sire.getLabel() + " is a " + sire.getSex() + " - a sire must be a HORSE or COLT.");
        }
        if (dam != null && !dam.sexEnum().isFemale()) {
            throw new IllegalArgumentException("Dam " + dam.getLabel() + " is a " + dam.getSex() + " - a dam must be a MARE or FILLY.");
        }
        checkFoaledBefore(sire, form.getBirthDate(), "Sire");
        checkFoaledBefore(dam, form.getBirthDate(), "Dam");

        horse.setRegistrationNo(form.getRegistrationNo());
        horse.setRegisteredName(form.getRegisteredName().trim());
        horse.setBirthDate(form.getBirthDate());
        horse.setSex(sex.name());
        horse.setBreed(form.getBreed());
        horse.setColor(form.getColor());
        horse.setCountryOfBirth(form.getCountryOfBirth());
        horse.setSire(sire);
        horse.setDam(dam);
        return repository.save(horse);
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public StatusChange changeStatus(Long id, String target, Long expectedVersion) {
        Horse horse = repository.lockById(id).orElseThrow(() -> new NotFoundException("Horse " + id));
        horse.assertVersion(expectedVersion);
        HorseStatus from = horse.statusEnum();
        HorseStatus to;
        try {
            to = HorseStatus.valueOf(target);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new IllegalArgumentException("Unknown status " + target);
        }
        if (!from.canMoveTo(to)) {
            throw new IllegalStateException("A " + from + " horse cannot become " + to + ".");
        }
        String feeMessage = null;
        if (to == HorseStatus.ACTIVE) {
            List<HorseOwnership> owners = ownershipRepository.findInForce(id, todayUtc());
            BigDecimal total = ownershipTotal(owners);
            if (total.compareTo(new BigDecimal("100")) != 0) {
                throw new IllegalStateException("Ownership in force today totals " + total.stripTrailingZeros().toPlainString()
                        + " % - record owners totalling 100 % before activating.");
            }
            if (from == HorseStatus.PENDING) {
                feeMessage = publishRegistrationFee(horse, owners);
            }
        }
        horse.setStatus(to.name());
        return new StatusChange(repository.save(horse), from, to, feeMessage);
    }

    private String publishRegistrationFee(Horse horse, List<HorseOwnership> owners) {
        LegalEntityRef entity = lookups.defaultEntity();
        FeeSchedule fee = fees.activeFee(entity.getId(), FEE_REGISTRATION).orElse(null);
        if (fee == null || fee.getAmount().signum() <= 0) {
            return "No active HORSE / " + FEE_REGISTRATION + " fee for " + entity.getCode() + " - no registration fee charged.";
        }
        Long mainOwner = owners.isEmpty() ? null : owners.get(0).getOwner().getId();   // ordered by share desc
        String reference = "HREG-" + horse.getRegistrationNo();
        publisher.publish(entity.getId(), EVENT_REGISTRATION_FEE, reference, todayUtc(), fee.getCurrency(),
                fee.getAmount(), mainOwner, "Registration fee " + horse.getLabel());
        return "Registration fee " + fee.getAmount().toPlainString() + " " + fee.getCurrency()
                + " sent to the GL (" + reference + ").";
    }

    // ------------------------------------------------------------------ rules

    private void requireRef(String domain, String key, String what) {
        if (!ref.isValidKey(domain, key)) {
            throw new IllegalArgumentException("Unknown " + what + " '" + key + "' (Reference Data > " + domain + ").");
        }
    }

    private Horse parent(Long parentId, Horse horse, String role) {
        if (parentId == null) {
            return null;
        }
        if (Objects.equals(parentId, horse.getId())) {
            throw new IllegalArgumentException(role + " cannot be the horse itself.");
        }
        Horse parent = repository.findWithParents(parentId)
                .orElseThrow(() -> new IllegalArgumentException(role + " " + parentId + " does not exist."));
        if (!horse.isNew() && isAncestor(horse.getId(), parent)) {
            throw new IllegalArgumentException(role + " " + parent.getLabel() + " is a descendant of this horse.");
        }
        return parent;
    }

    /** True when horseId appears among the ancestors of candidate (or is the candidate). */
    private boolean isAncestor(Long horseId, Horse candidate) {
        Set<Long> visited = new HashSet<>();
        java.util.ArrayDeque<Horse> queue = new java.util.ArrayDeque<>();
        queue.add(candidate);
        while (!queue.isEmpty()) {
            Horse current = queue.poll();
            if (current == null || !visited.add(current.getId())) {
                continue;
            }
            if (current.getId().equals(horseId)) {
                return true;
            }
            if (visited.size() > 500) {
                break;
            }
            Horse loaded = repository.findWithParents(current.getId()).orElse(null);
            if (loaded != null) {
                if (loaded.getSire() != null) {
                    queue.add(loaded.getSire());
                }
                if (loaded.getDam() != null) {
                    queue.add(loaded.getDam());
                }
            }
        }
        return false;
    }

    private static void checkFoaledBefore(Horse parent, LocalDate birthDate, String role) {
        if (parent != null && parent.getBirthDate() != null && birthDate != null
                && !parent.getBirthDate().isBefore(birthDate)) {
            throw new IllegalArgumentException(role + " " + parent.getLabel() + " was foaled on " + parent.getBirthDate()
                    + " - a parent must be foaled before the horse (" + birthDate + ").");
        }
    }

    private void checkSexChangeAllowed(Horse horse, HorseSex newSex) {
        if (newSex.name().equals(horse.getSex())) {
            return;
        }
        if (!newSex.isMaleEntire() && repository.countAsSire(horse.getId()) > 0) {
            throw new IllegalArgumentException("This horse is recorded as a sire - its sex must stay HORSE or COLT.");
        }
        if (!newSex.isFemale() && repository.countAsDam(horse.getId()) > 0) {
            throw new IllegalArgumentException("This horse is recorded as a dam - its sex must stay MARE or FILLY.");
        }
    }

    private void checkBirthDateAgainstOffspring(Horse horse, LocalDate birthDate) {
        if (birthDate == null) {
            return;
        }
        for (Horse child : repository.findOffspring(horse.getId())) {
            if (child.getBirthDate() != null && !birthDate.isBefore(child.getBirthDate())) {
                throw new IllegalArgumentException("Offspring " + child.getLabel() + " was foaled on " + child.getBirthDate()
                        + " - the foaling date must be earlier.");
            }
        }
    }

    private Specification<Horse> spec(HorseFilter f) {
        Specification<Horse> spec = Specs.<Horse>all()
                .and(Specs.containsAny(f.q(), "registeredName", "registrationNo"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("sex", f.sex()))
                .and(Specs.equal("breed", f.breed()));
        if (f.withdrawn() != null) {
            Set<Long> withdrawn = withdrawnNow();
            if (Boolean.TRUE.equals(f.withdrawn())) {
                spec = spec.and((root, query, cb) -> withdrawn.isEmpty() ? cb.disjunction() : root.get("id").in(withdrawn));
            } else if (!withdrawn.isEmpty()) {
                spec = spec.and((root, query, cb) -> cb.not(root.get("id").in(withdrawn)));
            }
        }
        return spec;
    }
}
