package com.rollingstone.turfclub.treasury.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.GlAccountRef;
import com.rollingstone.turfclub.common.lookup.GlAccountRefRepository;
import com.rollingstone.turfclub.common.lookup.GlBalanceReader;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.treasury.domain.BankAccount;
import com.rollingstone.turfclub.treasury.form.BankAccountForm;
import com.rollingstone.turfclub.treasury.repository.BankAccountRepository;

/** Bank accounts, each tied to one GL cash account (ASSET, posting); the GL account and currency never change. */
@Service
@Transactional(readOnly = true)
public class BankAccountService {

    private final BankAccountRepository repository;
    private final GlAccountRefRepository accountRepository;
    private final GlBalanceReader gl;
    private final TreasurySettings settings;

    public BankAccountService(BankAccountRepository repository, GlAccountRefRepository accountRepository, GlBalanceReader gl,
                              TreasurySettings settings) {
        this.repository = repository;
        this.accountRepository = accountRepository;
        this.gl = gl;
        this.settings = settings;
    }

    public List<BankAccount> all() {
        return repository.findAllWithGl();
    }

    public List<BankAccount> active() {
        return repository.findActive();
    }

    public BankAccount get(Long id) {
        return repository.findWithGl(id).orElseThrow(() -> new NotFoundException("Bank account " + id));
    }

    /** Posting ASSET accounts not used by another bank account (plus the account's own). */
    public List<GlAccountRef> cashAccounts(BankAccount current) {
        return accountRepository.findPosting(settings.defaultEntityId(), List.of("ASSET")).stream()
                .filter(a -> (current != null && a.getId().equals(current.getGlAccount().getId())) || repository.countGl(a.getId()) == 0)
                .toList();
    }

    /** Book balance of the bank today (GL debit balance of its account). */
    public BigDecimal bookBalance(BankAccount b) {
        return gl.balance(b.getGlAccount().getId(), settings.today());
    }

    @Transactional
    public BankAccount save(BankAccountForm form) {
        if (!BankAccount.ACTIVE.equals(form.getStatus()) && !BankAccount.CLOSED.equals(form.getStatus())) {
            throw new IllegalArgumentException("Status is ACTIVE or CLOSED.");
        }
        BankAccount b;
        if (form.getId() == null) {
            GlAccountRef gla = accountRepository.findById(form.getGlAccountId())
                    .filter(a -> a.isUsable() && "ASSET".equals(a.getAccountType()))
                    .orElseThrow(() -> new IllegalArgumentException("Select an active ASSET posting account."));
            if (repository.countGl(gla.getId()) > 0) {
                throw new IllegalArgumentException("Another bank account already uses " + gla.getLabel() + ".");
            }
            b = new BankAccount();
            b.setEntityId(gla.getEntityId());
            b.setGlAccount(gla);
            b.setCurrency(form.getCurrency());
        } else {
            b = get(form.getId());
            b.assertVersion(form.getVersionNo());
        }
        b.setBankName(form.getBankName().trim());
        b.setAccountMask(form.getAccountMask().trim());
        b.setStatus(form.getStatus());
        return repository.save(b);
    }
}
