package com.rollingstone.turfclub.gl.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.AccountingEventRequest;
import com.rollingstone.turfclub.common.integration.AccountingEventResult;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.domain.JournalStatus;
import com.rollingstone.turfclub.gl.domain.PostingRule;
import com.rollingstone.turfclub.gl.repository.GlAccountRepository;
import com.rollingstone.turfclub.gl.repository.PostingRuleRepository;

/**
 * Turns an accounting event from another module into a posted journal:
 * idempotency check -> posting rule -> two-line DRAFT journal (own transaction) -> post_journal (own transaction).
 * A DRAFT left by an earlier failed attempt is rebuilt, so a fixed posting rule or a reopened period
 * takes effect on the next retry.
 */
@Service
public class AccountingEventService {

    private static final Logger log = LoggerFactory.getLogger(AccountingEventService.class);

    private final JournalService journalService;
    private final JournalPostingService postingService;
    private final PostingRuleRepository ruleRepository;
    private final GlAccountRepository accountRepository;

    public AccountingEventService(JournalService journalService, JournalPostingService postingService,
                                  PostingRuleRepository ruleRepository, GlAccountRepository accountRepository) {
        this.journalService = journalService;
        this.postingService = postingService;
        this.ruleRepository = ruleRepository;
        this.accountRepository = accountRepository;
    }

    /** The event's account (Stage 8 override) or the rule's; overrides must be active posting accounts of the entity. */
    private GlAccount override(Long entityId, String code, GlAccount ruleAccount) {
        if (code == null || code.isBlank()) {
            return ruleAccount;
        }
        GlAccount a = accountRepository.findByCode(entityId, code.trim())
                .orElseThrow(() -> new IllegalArgumentException("Account " + code + " does not exist for entity " + entityId + "."));
        if (!Boolean.TRUE.equals(a.getAllowPosting()) || !Boolean.TRUE.equals(a.getActive())) {
            throw new IllegalArgumentException("Account " + code + " is not an active posting account.");
        }
        return a;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AccountingEventResult process(AccountingEventRequest event) {
        Journal existing = journalService.findBySource(event.entityId(), event.sourceModule(), event.sourceReference());
        if (existing != null && !existing.isDraft()) {
            return new AccountingEventResult(existing.getId(), existing.getJournalNo(), existing.getStatus(), true);
        }
        if (existing != null) {
            journalService.deleteDraft(existing.getId());
        }
        PostingRule rule = ruleRepository.findActive(event.entityId(), event.sourceModule(), event.eventCode())
                .orElseThrow(() -> new IllegalArgumentException("No active posting rule for " + event.sourceModule()
                        + " / " + event.eventCode() + " - add one under General Ledger > Posting Rules."));
        GlAccount debit = override(event.entityId(), event.debitAccountCode(), rule.getDebitAccount());
        GlAccount credit = override(event.entityId(), event.creditAccountCode(), rule.getCreditAccount());
        if (debit.getId().equals(credit.getId())) {
            throw new IllegalArgumentException("Debit and credit account are both " + debit.getAccountCode() + ".");
        }
        Journal journal = journalService.createFromEvent(event.entityId(), event.sourceModule(), event.eventCode(),
                event.sourceReference(), event.eventDate(), event.currency(), event.amount(), event.partyId(),
                event.description(), debit, credit);
        postingService.post(journal.getId());
        log.info("Accounting event {}/{} {} posted as {}", event.sourceModule(), event.eventCode(),
                event.sourceReference(), journal.getJournalNo());
        return new AccountingEventResult(journal.getId(), journal.getJournalNo(), JournalStatus.POSTED.name(), false);
    }
}
