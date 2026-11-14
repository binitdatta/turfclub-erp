package com.rollingstone.turfclub.gl.service;

import java.util.List;
import java.util.Locale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.domain.PostingRule;
import com.rollingstone.turfclub.gl.form.PostingRuleForm;
import com.rollingstone.turfclub.gl.repository.PostingRuleRepository;

import jakarta.persistence.EntityManager;

@Service
@Transactional(readOnly = true)
public class PostingRuleService {

    private final PostingRuleRepository repository;
    private final AccountService accountService;
    private final EntityManager entityManager;

    public PostingRuleService(PostingRuleRepository repository, AccountService accountService, EntityManager entityManager) {
        this.repository = repository;
        this.accountService = accountService;
        this.entityManager = entityManager;
    }

    public Page<PostingRule> search(String q, Long entityId, String module, Boolean active, Pageable pageable) {
        return repository.findAll(spec(q, entityId, module, active), pageable);
    }

    public List<PostingRule> export(String q, Long entityId, String module, Boolean active, Sort sort) {
        return repository.findAll(spec(q, entityId, module, active), sort);
    }

    public PostingRule get(Long id) {
        return repository.findWithRelations(id).orElseThrow(() -> new NotFoundException("Posting rule " + id));
    }

    @Transactional
    public PostingRule save(PostingRuleForm form) {
        PostingRule rule = form.getId() == null ? new PostingRule() : get(form.getId());
        rule.assertVersion(form.getVersionNo());
        GlAccount debit = accountService.get(form.getDebitAccountId());
        GlAccount credit = accountService.get(form.getCreditAccountId());
        for (GlAccount account : List.of(debit, credit)) {
            if (!account.getEntity().getId().equals(form.getEntityId())) {
                throw new IllegalArgumentException("Account " + account.getAccountCode() + " belongs to another legal entity.");
            }
            if (!Boolean.TRUE.equals(account.getAllowPosting()) || !Boolean.TRUE.equals(account.getActive())) {
                throw new IllegalArgumentException("Account " + account.getAccountCode() + " is not an active posting account.");
            }
        }
        if (rule.isNew()) {
            rule.setEntity(entityManager.getReference(LegalEntityRef.class, form.getEntityId()));
        }
        rule.setSourceModule(form.getSourceModule().trim().toUpperCase(Locale.ROOT));
        rule.setEventCode(form.getEventCode());
        rule.setDebitAccount(debit);
        rule.setCreditAccount(credit);
        rule.setActive(form.isActive());
        return repository.save(rule);
    }

    private Specification<PostingRule> spec(String q, Long entityId, String module, Boolean active) {
        return Specs.<PostingRule>all()
                .and(Specs.containsAny(q, "eventCode", "debitAccount.accountCode", "creditAccount.accountCode"))
                .and(Specs.equal("entity.id", entityId))
                .and(Specs.equal("sourceModule", module))
                .and(Specs.equal("active", active));
    }
}
