package com.rollingstone.turfclub.gl.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.gl.domain.AccountType;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.form.AccountForm;
import com.rollingstone.turfclub.gl.repository.GlAccountRepository;

import jakarta.persistence.EntityManager;

@Service
@Transactional(readOnly = true)
public class AccountService {

    private final GlAccountRepository repository;
    private final EntityManager entityManager;

    public AccountService(GlAccountRepository repository, EntityManager entityManager) {
        this.repository = repository;
        this.entityManager = entityManager;
    }

    public Page<GlAccount> search(String q, Long entityId, AccountType type, Boolean posting, Boolean active, Pageable pageable) {
        return repository.findAll(spec(q, entityId, type, posting, active), pageable);
    }

    public List<GlAccount> export(String q, Long entityId, AccountType type, Boolean posting, Boolean active, Sort sort) {
        return repository.findAll(spec(q, entityId, type, posting, active), sort);
    }

    public GlAccount get(Long id) {
        return repository.findWithRelations(id).orElseThrow(() -> new NotFoundException("GL account " + id));
    }

    public List<GlAccount> postingAccounts(Long entityId) {
        return entityId == null ? repository.findAllPostingAccounts() : repository.findPostingAccounts(entityId);
    }

    public List<GlAccount> headerAccounts(Long entityId) {
        return entityId == null ? List.of() : repository.findHeaderAccounts(entityId);
    }

    public List<GlAccount> accountsOf(Long entityId) {
        return repository.findByEntityOrdered(entityId);
    }

    @Transactional
    public GlAccount save(AccountForm form) {
        GlAccount account = form.getId() == null ? new GlAccount() : get(form.getId());
        account.assertVersion(form.getVersionNo());
        if (account.isNew()) {
            account.setEntity(entityManager.getReference(LegalEntityRef.class, form.getEntityId()));
            account.setAccountCode(form.getAccountCode());
        } else if (!account.getEntity().getId().equals(form.getEntityId())) {
            throw new IllegalArgumentException("The legal entity of an existing account cannot change.");
        }
        if (!form.isAllowPosting() && !account.isNew() && Boolean.TRUE.equals(account.getAllowPosting())) {
            // turning a posting account into a header account is fine only if nothing was posted to it
            Long used = entityManager.createQuery(
                    "select count(l) from JournalLine l where l.account.id = :id", Long.class)
                    .setParameter("id", account.getId()).getSingleResult();
            if (used > 0) {
                throw new IllegalArgumentException("Account has journal lines and must remain a posting account.");
            }
        }
        if (form.isAllowPosting() && !account.isNew() && repository.countChildren(account.getId()) > 0) {
            throw new IllegalArgumentException("Account has child accounts, so it must stay a header (non-posting) account.");
        }
        GlAccount parent = null;
        if (form.getParentId() != null) {
            parent = get(form.getParentId());
            if (parent.getId().equals(account.getId())) {
                throw new IllegalArgumentException("An account cannot be its own parent.");
            }
            if (!parent.getEntity().getId().equals(form.getEntityId())) {
                throw new IllegalArgumentException("Parent account belongs to another legal entity.");
            }
            if (Boolean.TRUE.equals(parent.getAllowPosting())) {
                throw new IllegalArgumentException("Parent must be a header (non-posting) account.");
            }
            if (!parent.getAccountType().equals(form.getAccountType().name())) {
                throw new IllegalArgumentException("Parent account type is " + parent.getAccountType()
                        + "; child accounts must have the same type.");
            }
        }
        account.setParent(parent);
        account.setName(form.getName());
        account.setAccountType(form.getAccountType());
        account.setAllowPosting(form.isAllowPosting());
        account.setActive(form.isActive());
        return repository.save(account);
    }

    private Specification<GlAccount> spec(String q, Long entityId, AccountType type, Boolean posting, Boolean active) {
        return Specs.<GlAccount>all()
                .and(Specs.containsAny(q, "accountCode", "name"))
                .and(Specs.equal("entity.id", entityId))
                .and(Specs.equal("accountType", type == null ? null : type.name()))
                .and(Specs.equal("allowPosting", posting))
                .and(Specs.equal("active", active));
    }
}
