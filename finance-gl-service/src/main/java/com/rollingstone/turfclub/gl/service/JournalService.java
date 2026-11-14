package com.rollingstone.turfclub.gl.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.lookup.LegalEntityRef;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.gl.domain.FiscalPeriod;
import com.rollingstone.turfclub.gl.domain.GlAccount;
import com.rollingstone.turfclub.gl.domain.Journal;
import com.rollingstone.turfclub.gl.domain.JournalLine;
import com.rollingstone.turfclub.gl.domain.PostingRule;
import com.rollingstone.turfclub.gl.form.JournalForm;
import com.rollingstone.turfclub.gl.form.JournalLineForm;
import com.rollingstone.turfclub.gl.repository.GlAccountRepository;
import com.rollingstone.turfclub.gl.repository.JournalRepository;

import jakarta.persistence.EntityManager;

/**
 * Creates and edits DRAFT journals. Posting and reversal go through {@link JournalPostingService}
 * (stored procedures in their own transaction).
 */
@Service
@Transactional(readOnly = true)
public class JournalService {

    public static final String MANUAL_SOURCE = "GL";

    private final JournalRepository repository;
    private final GlAccountRepository accountRepository;
    private final PeriodService periodService;
    private final DocumentNumberService numbers;
    private final EntityManager entityManager;

    public JournalService(JournalRepository repository, GlAccountRepository accountRepository, PeriodService periodService,
                          DocumentNumberService numbers, EntityManager entityManager) {
        this.repository = repository;
        this.accountRepository = accountRepository;
        this.periodService = periodService;
        this.numbers = numbers;
        this.entityManager = entityManager;
    }

    public Page<Journal> search(JournalFilter filter, Pageable pageable) {
        return repository.findAll(spec(filter), pageable);
    }

    public List<Journal> export(JournalFilter filter, Sort sort) {
        return repository.findAll(spec(filter), sort);
    }

    public Journal get(Long id) {
        return repository.findWithDetails(id).orElseThrow(() -> new NotFoundException("Journal " + id));
    }

    public Journal findReversalOf(Long id) {
        return repository.findReversalOf(id).orElse(null);
    }

    public Journal findBySource(Long entityId, String module, String reference) {
        return repository.findBySource(entityId, module, reference).orElse(null);
    }

    /** Validates the filled rows; returns messages (empty list = ok). Balance is checked again at posting. */
    public List<String> validateLines(JournalForm form) {
        List<JournalLineForm> rows = form.filledLines();
        List<String> errors = new java.util.ArrayList<>();
        if (rows.size() < 2) {
            errors.add("A journal needs at least two lines.");
        }
        int i = 0;
        for (JournalLineForm row : form.getLines()) {
            i++;
            if (row == null || row.isBlank()) {
                continue;
            }
            if (row.getAccountId() == null) {
                errors.add("Line " + i + ": select an account.");
            }
            boolean hasDebit = row.debitOrZero().signum() > 0;
            boolean hasCredit = row.creditOrZero().signum() > 0;
            if (row.debitOrZero().signum() < 0 || row.creditOrZero().signum() < 0) {
                errors.add("Line " + i + ": amounts cannot be negative.");
            } else if (hasDebit == hasCredit) {
                errors.add("Line " + i + ": enter either a debit or a credit amount.");
            }
        }
        return errors;
    }

    @Transactional
    public Journal saveManual(JournalForm form) {
        Journal journal = form.getId() == null ? new Journal() : get(form.getId());
        if (!journal.isNew() && !journal.isDraft()) {
            throw new IllegalStateException("Only DRAFT journals can be edited.");
        }
        journal.assertVersion(form.getVersionNo());
        FiscalPeriod period = openPeriod(form.getEntityId(), form.getJournalDate());
        if (journal.isNew()) {
            journal.setEntity(entityManager.getReference(LegalEntityRef.class, form.getEntityId()));
            journal.setJournalNo(numbers.next(form.getEntityId(), "JNL", form.getJournalDate()));
            journal.setSourceModule(MANUAL_SOURCE);
        } else if (!journal.getEntity().getId().equals(form.getEntityId())) {
            throw new IllegalArgumentException("The legal entity of an existing journal cannot change.");
        }
        journal.setPeriod(period);
        journal.setJournalDate(form.getJournalDate());
        journal.setCurrency(form.getCurrency());
        journal.setSourceReference(form.getReference());

        Map<Long, GlAccount> accounts = accountRepository.findPostingAccounts(form.getEntityId()).stream()
                .collect(Collectors.toMap(GlAccount::getId, Function.identity()));
        // replace the lines: delete first (flush) so the (journal_id, line_no) unique key never collides
        journal.getLines().clear();
        if (!journal.isNew()) {
            repository.flush();
        }
        int lineNo = 0;
        for (JournalLineForm row : form.filledLines()) {
            GlAccount account = accounts.get(row.getAccountId());
            if (account == null) {
                throw new IllegalArgumentException("Account " + row.getAccountId()
                        + " is not an active posting account of this legal entity.");
            }
            JournalLine line = new JournalLine();
            line.setLineNo(++lineNo);
            line.setAccount(account);
            line.setDescription(row.getDescription());
            line.setDebit(row.debitOrZero());
            line.setCredit(row.creditOrZero());
            line.setPartyId(row.getPartyId());
            journal.addLine(line);
        }
        return repository.save(journal);
    }

    /** Two-line DRAFT journal from an accounting event and its posting rule. */
    @Transactional
    public Journal createFromEvent(Long entityId, String module, String eventCode, String reference, LocalDate date,
                                   String currency, BigDecimal amount, Long partyId, String description,
                                   GlAccount debitAccount, GlAccount creditAccount) {
        FiscalPeriod period = openPeriod(entityId, date);
        Journal journal = new Journal();
        journal.setEntity(entityManager.getReference(LegalEntityRef.class, entityId));
        journal.setPeriod(period);
        journal.setJournalNo(numbers.next(entityId, "AEV", date));
        journal.setJournalDate(date);
        journal.setCurrency(currency);
        journal.setSourceModule(module);
        journal.setSourceReference(reference);
        String text = description == null || description.isBlank() ? module + " " + eventCode + " " + reference : description;
        JournalLine debit = new JournalLine();
        debit.setLineNo(1);
        debit.setAccount(debitAccount);
        debit.setDescription(truncate(text, 255));
        debit.setDebit(amount);
        debit.setCredit(BigDecimal.ZERO);
        debit.setPartyId(partyId);
        journal.addLine(debit);
        JournalLine credit = new JournalLine();
        credit.setLineNo(2);
        credit.setAccount(creditAccount);
        credit.setDescription(truncate(text, 255));
        credit.setDebit(BigDecimal.ZERO);
        credit.setCredit(amount);
        credit.setPartyId(partyId);
        journal.addLine(credit);
        return repository.save(journal);
    }

    @Transactional
    public void deleteDraft(Long id) {
        Journal journal = get(id);
        if (!journal.isDraft()) {
            throw new IllegalStateException("Only DRAFT journals can be deleted - reverse a posted journal instead.");
        }
        repository.delete(journal);
    }

    public FiscalPeriod openPeriod(Long entityId, LocalDate date) {
        FiscalPeriod period = periodService.covering(entityId, date);
        if (!period.isOpen()) {
            throw new IllegalStateException("Fiscal period " + period.getPeriodCode() + " is " + period.getStatus()
                    + " - choose a date in an OPEN period.");
        }
        return period;
    }

    private Specification<Journal> spec(JournalFilter f) {
        return Specs.<Journal>all()
                .and(Specs.containsAny(f.getQ(), "journalNo", "sourceReference"))
                .and(Specs.equal("entity.id", f.getEntityId()))
                .and(Specs.equal("period.id", f.getPeriodId()))
                .and(Specs.equal("status", f.getStatus()))
                .and(Specs.equal("sourceModule", f.getSourceModule()))
                .and(Specs.dateFrom("journalDate", f.getFrom()))
                .and(Specs.dateTo("journalDate", f.getTo()));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
