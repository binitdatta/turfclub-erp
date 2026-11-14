package com.rollingstone.turfclub.membership.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.PartyRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.refdata.RefDataService;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.membership.domain.ClubMember;
import com.rollingstone.turfclub.membership.domain.MemberDependent;
import com.rollingstone.turfclub.membership.domain.MemberStatus;
import com.rollingstone.turfclub.membership.domain.MembershipPlan;
import com.rollingstone.turfclub.membership.form.ApplicationForm;
import com.rollingstone.turfclub.membership.form.DependentForm;
import com.rollingstone.turfclub.membership.repository.ClubMemberRepository;
import com.rollingstone.turfclub.membership.repository.MemberDependentRepository;
import com.rollingstone.turfclub.membership.repository.MembershipPlanRepository;

import jakarta.persistence.EntityManager;

/**
 * Members and dependents. One membership per party (the member number MBR-yyyy-nnnnnn is generated). Activation
 * raises and invoices the first year (MEMBERSHIP_FEE). Hospitality asks {@link #standing} whether a member - or a
 * dependent using the member's account - may book and charge.
 */
@Service
@Transactional(readOnly = true)
public class MemberService {

    public static final String RELATIONSHIP_DOMAIN = "DEPENDENT_RELATIONSHIP";

    public record MemberFilter(String q, String status, Long planId) {
    }

    /** Can this member (or dependent) use the club today? */
    public record Standing(ClubMember member, MemberDependent dependent, boolean inGoodStanding, List<String> reasons) {
    }

    private final ClubMemberRepository repository;
    private final MemberDependentRepository dependentRepository;
    private final MembershipPlanRepository planRepository;
    private final RenewalService renewalService;
    private final MembershipSettings settings;
    private final DocumentNumberService numbers;
    private final RefDataService refData;
    private final EntityManager entityManager;

    public MemberService(ClubMemberRepository repository, MemberDependentRepository dependentRepository,
                         MembershipPlanRepository planRepository, RenewalService renewalService, MembershipSettings settings,
                         DocumentNumberService numbers, RefDataService refData, EntityManager entityManager) {
        this.repository = repository;
        this.dependentRepository = dependentRepository;
        this.planRepository = planRepository;
        this.renewalService = renewalService;
        this.settings = settings;
        this.numbers = numbers;
        this.refData = refData;
        this.entityManager = entityManager;
    }

    public Page<ClubMember> search(MemberFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<ClubMember> export(MemberFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public ClubMember get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Member " + id));
    }

    public List<MemberDependent> dependents(Long memberId) {
        return dependentRepository.findByMember(memberId);
    }

    public List<ClubMember> expiringWithin(int days) {
        return repository.findActiveExpiringBy(settings.today().plusDays(days));
    }

    @Transactional
    public ClubMember apply(ApplicationForm form) {
        PartyRef party = entityManager.find(PartyRef.class, form.getPartyId());
        if (party == null) {
            throw new IllegalArgumentException("Party " + form.getPartyId() + " does not exist.");
        }
        if (!"ACTIVE".equals(party.getStatus())) {
            throw new IllegalArgumentException(party.getDisplayName() + " is " + party.getStatus() + " in Core.");
        }
        if (repository.countByParty(party.getId()) > 0) {
            throw new IllegalArgumentException(party.getDisplayName() + " already has a membership (one per party).");
        }
        MembershipPlan plan = planRepository.findWithEntity(form.getPlanId())
                .orElseThrow(() -> new IllegalArgumentException("Plan " + form.getPlanId() + " does not exist."));
        LocalDate today = settings.today();
        if (form.getJoinedOn().isBefore(today.minusDays(31))) {
            throw new IllegalArgumentException("The joining date can be at most a month in the past.");
        }
        ClubMember member = new ClubMember();
        member.setParty(party);
        member.setPlan(plan);
        member.setJoinedOn(form.getJoinedOn());
        member.setMemberNumber(numbers.next(plan.getEntity().getId(), "MBR", form.getJoinedOn()));
        member.setStatus(MemberStatus.APPLIED.name());
        return repository.save(member);
    }

    /** APPLIED -> ACTIVE: the first year is raised and invoiced (MEMBERSHIP_FEE). */
    @Transactional
    public ClubMember activate(Long id, Long expectedVersion) {
        ClubMember member = lock(id, expectedVersion);
        if (!member.is(MemberStatus.APPLIED)) {
            throw new IllegalStateException("Only an APPLIED membership can be activated.");
        }
        member.setStatus(MemberStatus.ACTIVE.name());
        renewalService.firstYear(member);
        return repository.save(member);
    }

    @Transactional
    public ClubMember suspend(Long id, Long expectedVersion) {
        ClubMember member = lock(id, expectedVersion);
        if (!member.is(MemberStatus.ACTIVE)) {
            throw new IllegalStateException("Only an ACTIVE membership can be suspended.");
        }
        member.setStatus(MemberStatus.SUSPENDED.name());
        return repository.save(member);
    }

    @Transactional
    public ClubMember reinstate(Long id, Long expectedVersion) {
        ClubMember member = lock(id, expectedVersion);
        if (!member.is(MemberStatus.SUSPENDED)) {
            throw new IllegalStateException("Only a SUSPENDED membership can be reinstated.");
        }
        boolean lapsed = member.getExpiresOn() != null && member.getExpiresOn().isBefore(settings.today());
        member.setStatus(lapsed ? MemberStatus.EXPIRED.name() : MemberStatus.ACTIVE.name());
        return repository.save(member);
    }

    @Transactional
    public ClubMember cancel(Long id, Long expectedVersion) {
        ClubMember member = lock(id, expectedVersion);
        if (member.is(MemberStatus.CANCELLED)) {
            throw new IllegalStateException("The membership is already cancelled.");
        }
        member.setStatus(MemberStatus.CANCELLED.name());
        return repository.save(member);
    }

    /** Moves the member to another plan; the new fee applies from the next renewal raised. */
    @Transactional
    public ClubMember changePlan(Long id, Long expectedVersion, Long planId) {
        ClubMember member = lock(id, expectedVersion);
        if (member.is(MemberStatus.CANCELLED)) {
            throw new IllegalStateException("A cancelled membership cannot change plan.");
        }
        MembershipPlan plan = planRepository.findWithEntity(planId)
                .orElseThrow(() -> new IllegalArgumentException("Plan " + planId + " does not exist."));
        if (!plan.getEntity().getId().equals(member.getPlan().getEntity().getId())) {
            throw new IllegalArgumentException("The plan belongs to another legal entity.");
        }
        member.setPlan(plan);
        return repository.save(member);
    }

    @Transactional
    public MemberDependent addDependent(Long memberId, DependentForm form) {
        ClubMember member = repository.lockById(memberId).orElseThrow(() -> new NotFoundException("Member " + memberId));
        if (member.is(MemberStatus.CANCELLED)) {
            throw new IllegalStateException("A cancelled membership cannot take dependents.");
        }
        PartyRef party = entityManager.find(PartyRef.class, form.getPartyId());
        if (party == null) {
            throw new IllegalArgumentException("Party " + form.getPartyId() + " does not exist.");
        }
        if (party.getId().equals(member.getParty().getId())) {
            throw new IllegalArgumentException("A member cannot be their own dependent.");
        }
        if (!refData.isValidKey(RELATIONSHIP_DOMAIN, form.getRelationship())) {
            throw new IllegalArgumentException("Unknown relationship " + form.getRelationship() + " (reference data " + RELATIONSHIP_DOMAIN + ").");
        }
        if (dependentRepository.countPair(memberId, party.getId()) > 0) {
            throw new IllegalArgumentException(party.getDisplayName() + " is already a dependent of this member.");
        }
        if (form.getAccessUntil() != null && form.getAccessUntil().isBefore(settings.today())) {
            throw new IllegalArgumentException("Access cannot end in the past.");
        }
        MemberDependent dependent = new MemberDependent();
        dependent.setMember(member);
        dependent.setDependent(party);
        dependent.setRelationship(form.getRelationship());
        dependent.setAccessUntil(form.getAccessUntil());
        return dependentRepository.save(dependent);
    }

    /** Ends a dependent's access today. */
    @Transactional
    public MemberDependent endDependent(Long dependentId, Long expectedVersion) {
        MemberDependent dependent = dependentRepository.findDetailed(dependentId)
                .orElseThrow(() -> new NotFoundException("Dependent " + dependentId));
        dependent.assertVersion(expectedVersion);
        LocalDate yesterday = settings.today().minusDays(1);
        if (dependent.getAccessUntil() != null && dependent.getAccessUntil().isBefore(settings.today())) {
            throw new IllegalStateException("The dependent's access has already ended.");
        }
        dependent.setAccessUntil(yesterday);
        return dependentRepository.save(dependent);
    }

    /** Standing of a member id, or of a party (member or dependent) - used by hospitality bookings and charges. */
    public Standing standing(Long memberId, Long partyId) {
        LocalDate today = settings.today();
        ClubMember member = null;
        MemberDependent viaDependent = null;
        if (memberId != null) {
            member = repository.findDetailed(memberId).orElseThrow(() -> new NotFoundException("Member " + memberId));
        } else if (partyId != null) {
            member = repository.findByParty(partyId).orElse(null);
            if (member == null) {
                for (MemberDependent d : dependentRepository.findByDependentParty(partyId)) {
                    if (d.hasAccess(today)) {
                        viaDependent = d;
                        member = d.getMember();
                        break;
                    }
                }
            }
            if (member == null) {
                throw new NotFoundException("No membership for party " + partyId);
            }
        } else {
            throw new IllegalArgumentException("Give memberId or partyId.");
        }
        List<String> reasons = new ArrayList<>();
        if (!member.is(MemberStatus.ACTIVE)) {
            reasons.add("Membership " + member.getMemberNumber() + " is " + member.getStatus());
        } else if (member.getExpiresOn() != null && member.getExpiresOn().isBefore(today)) {
            reasons.add("Membership " + member.getMemberNumber() + " expired on " + member.getExpiresOn());
        }
        return new Standing(member, viaDependent, reasons.isEmpty(), reasons);
    }

    private ClubMember lock(Long id, Long expectedVersion) {
        ClubMember member = repository.lockById(id).orElseThrow(() -> new NotFoundException("Member " + id));
        member.assertVersion(expectedVersion);
        return member;
    }

    private Specification<ClubMember> spec(MemberFilter f) {
        return Specs.<ClubMember>all()
                .and(Specs.containsAny(f.q(), "memberNumber", "party.displayName", "party.externalRef"))
                .and(Specs.equal("status", f.status()))
                .and(Specs.equal("plan.id", f.planId()));
    }
}
