package com.rollingstone.turfclub.membership.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.membership.domain.MembershipPlan;
import com.rollingstone.turfclub.membership.form.PlanForm;
import com.rollingstone.turfclub.membership.repository.ClubMemberRepository;
import com.rollingstone.turfclub.membership.repository.MembershipPlanRepository;

import jakarta.persistence.EntityManager;

/** Membership plans. Entity and code are fixed once created; a new fee applies to renewals raised afterwards. */
@Service
@Transactional(readOnly = true)
public class PlanService {

    private final MembershipPlanRepository repository;
    private final ClubMemberRepository memberRepository;
    private final EntityManager entityManager;

    public PlanService(MembershipPlanRepository repository, ClubMemberRepository memberRepository, EntityManager entityManager) {
        this.repository = repository;
        this.memberRepository = memberRepository;
        this.entityManager = entityManager;
    }

    public List<MembershipPlan> all() {
        return repository.findAllWithEntity();
    }

    public MembershipPlan get(Long id) {
        return repository.findWithEntity(id).orElseThrow(() -> new NotFoundException("Membership plan " + id));
    }

    public long liveMembers(Long planId) {
        return memberRepository.countLiveOnPlan(planId);
    }

    @Transactional
    public MembershipPlan save(PlanForm form) {
        MembershipPlan plan = form.getId() == null ? new MembershipPlan() : get(form.getId());
        plan.assertVersion(form.getVersionNo());
        if (plan.isNew()) {
            LegalEntityRef entity = entityManager.find(LegalEntityRef.class, form.getEntityId());
            if (entity == null) {
                throw new IllegalArgumentException("Legal entity " + form.getEntityId() + " does not exist.");
            }
            if (repository.countCode(entity.getId(), form.getCode()) > 0) {
                throw new IllegalArgumentException("Plan " + form.getCode() + " already exists for " + entity.getCode() + ".");
            }
            plan.setEntity(entity);
            plan.setCode(form.getCode());
        }
        plan.setName(form.getName().trim());
        plan.setAnnualFee(form.getAnnualFee().setScale(2));
        plan.setCurrency(form.getCurrency());
        plan.setMaxGuests(form.getMaxGuests().shortValue());
        return repository.save(plan);
    }
}
