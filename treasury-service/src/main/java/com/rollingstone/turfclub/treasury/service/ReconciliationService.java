package com.rollingstone.turfclub.treasury.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.lookup.GlBalanceReader;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.treasury.domain.BankAccount;
import com.rollingstone.turfclub.treasury.domain.BankReconciliation;
import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.domain.JournalLineRef;
import com.rollingstone.turfclub.treasury.domain.ReconciliationLine;
import com.rollingstone.turfclub.treasury.domain.ReconciliationStatus;
import com.rollingstone.turfclub.treasury.domain.TransactionStatus;
import com.rollingstone.turfclub.treasury.form.ReconciliationForm;
import com.rollingstone.turfclub.treasury.repository.BankAccountRepository;
import com.rollingstone.turfclub.treasury.repository.BankReconciliationRepository;
import com.rollingstone.turfclub.treasury.repository.BankTransactionRepository;
import com.rollingstone.turfclub.treasury.repository.JournalLineRefRepository;
import com.rollingstone.turfclub.treasury.repository.ReconciliationLineRepository;

/**
 * Bank reconciliation per statement. Each statement line up to the statement date is matched to one posted GL line on
 * the bank's GL account with the same amount (bank view: debit = money in) and a date within MATCH_WINDOW_DAYS.
 * AUTO-MATCH takes every line with exactly one candidate. COMPLETE needs every line matched and opening + matched =
 * closing balance; the lines become RECONCILED and the statement is final. GL lines not on any statement yet are the
 * outstanding items (e.g. a payment not yet presented): GL balance - outstanding = bank closing balance.
 */
@Service
@Transactional(readOnly = true)
public class ReconciliationService {

    public record Summary(BigDecimal opening, BigDecimal matched, BigDecimal expectedClosing, BigDecimal closing,
                          BigDecimal difference, BigDecimal glBalance, BigDecimal outstanding, BigDecimal bookDifference,
                          int unmatchedLines) {
    }

    public record AutoResult(int matched, int ambiguous, int noCandidate) {
    }

    private final BankReconciliationRepository repository;
    private final ReconciliationLineRepository lineRepository;
    private final BankTransactionRepository transactionRepository;
    private final BankAccountRepository accountRepository;
    private final JournalLineRefRepository journalLineRepository;
    private final GlBalanceReader gl;
    private final TreasurySettings settings;

    public ReconciliationService(BankReconciliationRepository repository, ReconciliationLineRepository lineRepository,
                                 BankTransactionRepository transactionRepository, BankAccountRepository accountRepository,
                                 JournalLineRefRepository journalLineRepository, GlBalanceReader gl, TreasurySettings settings) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.journalLineRepository = journalLineRepository;
        this.gl = gl;
        this.settings = settings;
    }

    public List<BankReconciliation> all() {
        return repository.findAllWithAccount();
    }

    public BankReconciliation get(Long id) {
        return repository.findDetailed(id).orElseThrow(() -> new NotFoundException("Reconciliation " + id));
    }

    public List<ReconciliationLine> lines(Long id) {
        return lineRepository.findByReconciliation(id);
    }

    public long countOpen() {
        return repository.countOpen();
    }

    /** Statement lines of the account up to the statement date not matched yet. */
    public List<BankTransaction> unmatched(BankReconciliation rec) {
        return transactionRepository.findUnmatched(rec.getBankAccount().getId(), rec.getStatementDate());
    }

    /** GL lines that could match the statement line (same amount, date window, not used elsewhere). */
    public List<JournalLineRef> candidates(BankReconciliation rec, BankTransaction t) {
        int window = settings.matchWindowDays(rec.getBankAccount().getEntityId());
        return journalLineRepository.findUnreconciled(rec.getBankAccount().getGlAccount().getId(), t.getValueDate().minusDays(window),
                        t.getValueDate().plusDays(window)).stream()
                .filter(l -> l.getAmount().compareTo(t.getAmount()) == 0).toList();
    }

    /** All GL lines on the bank account up to the statement date that no reconciliation has used. */
    public List<JournalLineRef> outstanding(BankReconciliation rec) {
        return journalLineRepository.findUnreconciled(rec.getBankAccount().getGlAccount().getId(), LocalDate.of(1900, 1, 1),
                rec.getStatementDate());
    }

    public BigDecimal lastClosing(Long accountId) {
        List<BankReconciliation> done = repository.findCompleted(accountId, PageRequest.of(0, 1));
        return done.isEmpty() ? BigDecimal.ZERO.setScale(2) : done.get(0).getClosingBalance();
    }

    public LocalDate lastStatementDate(Long accountId) {
        List<BankReconciliation> done = repository.findCompleted(accountId, PageRequest.of(0, 1));
        return done.isEmpty() ? null : done.get(0).getStatementDate();
    }

    public Summary summary(BankReconciliation rec) {
        BigDecimal matched = nz(lineRepository.sumMatched(rec.getId())).setScale(2, RoundingMode.HALF_UP);
        BigDecimal expected = rec.getOpeningBalance().add(matched);
        BigDecimal glBalance = gl.balance(rec.getBankAccount().getGlAccount().getId(), rec.getStatementDate());
        BigDecimal outstanding = outstanding(rec).stream().map(JournalLineRef::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(rec.getOpeningBalance(), matched, expected, rec.getClosingBalance(), rec.getClosingBalance().subtract(expected),
                glBalance, outstanding, glBalance.subtract(outstanding).subtract(rec.getClosingBalance()), unmatched(rec).size());
    }

    @Transactional
    public BankReconciliation start(ReconciliationForm form) {
        BankAccount account = accountRepository.lockById(form.getBankAccountId())
                .orElseThrow(() -> new IllegalArgumentException("Bank account " + form.getBankAccountId() + " does not exist."));
        LocalDate last = lastStatementDate(account.getId());
        if (last != null && !form.getStatementDate().isAfter(last)) {
            throw new IllegalArgumentException("The last completed statement is dated " + last + " - the next must be later.");
        }
        BankReconciliation rec = new BankReconciliation();
        rec.setBankAccount(account);
        rec.setStatementDate(form.getStatementDate());
        rec.setOpeningBalance((form.getOpeningBalance() != null ? form.getOpeningBalance() : lastClosing(account.getId())).setScale(2, RoundingMode.HALF_UP));
        rec.setClosingBalance(form.getClosingBalance().setScale(2, RoundingMode.HALF_UP));
        return repository.save(rec);
    }

    @Transactional
    public BankReconciliation updateBalances(Long id, Long versionNo, BigDecimal opening, BigDecimal closing) {
        BankReconciliation rec = open(id);
        rec.assertVersion(versionNo);
        if (opening != null) {
            rec.setOpeningBalance(opening.setScale(2, RoundingMode.HALF_UP));
        }
        if (closing != null) {
            rec.setClosingBalance(closing.setScale(2, RoundingMode.HALF_UP));
        }
        return repository.save(rec);
    }

    @Transactional
    public ReconciliationLine match(Long id, Long transactionId, Long journalLineId) {
        BankReconciliation rec = open(id);
        BankTransaction t = transactionRepository.lockById(transactionId).orElseThrow(() -> new NotFoundException("Bank transaction " + transactionId));
        if (!t.getBankAccount().getId().equals(rec.getBankAccount().getId())) {
            throw new IllegalArgumentException("The statement line belongs to another bank account.");
        }
        if (!t.is(TransactionStatus.IMPORTED)) {
            throw new IllegalStateException("Statement line " + t.getBankReference() + " is already " + t.getStatus() + ".");
        }
        if (t.getValueDate().isAfter(rec.getStatementDate())) {
            throw new IllegalArgumentException(t.getBankReference() + " is dated after the statement date.");
        }
        JournalLineRef jl = journalLineRepository.findDetailed(journalLineId)
                .orElseThrow(() -> new IllegalArgumentException("GL line " + journalLineId + " does not exist."));
        if (jl.getAmount().compareTo(t.getAmount()) != 0) {
            throw new IllegalArgumentException("The GL line is " + jl.getAmount() + ", the statement line " + t.getAmount() + " - amounts must agree.");
        }
        return matchLocked(rec, t, jl);
    }

    @Transactional
    public AutoResult autoMatch(Long id) {
        BankReconciliation rec = open(id);
        Set<Long> used = new HashSet<>();
        int matched = 0;
        int ambiguous = 0;
        int none = 0;
        for (BankTransaction t : unmatched(rec)) {
            List<JournalLineRef> c = candidates(rec, t).stream().filter(l -> !used.contains(l.getId())).toList();
            if (c.size() == 1) {
                BankTransaction locked = transactionRepository.lockById(t.getId()).orElseThrow();
                matchLocked(rec, locked, c.get(0));
                used.add(c.get(0).getId());
                matched++;
            } else if (c.isEmpty()) {
                none++;
            } else {
                ambiguous++;
            }
        }
        return new AutoResult(matched, ambiguous, none);
    }

    @Transactional
    public void unmatch(Long id, Long lineId) {
        open(id);
        ReconciliationLine l = lineRepository.findById(lineId).filter(x -> x.getReconciliation().getId().equals(id))
                .orElseThrow(() -> new NotFoundException("Match " + lineId));
        BankTransaction t = transactionRepository.lockById(l.getTransaction().getId()).orElseThrow();
        lineRepository.delete(l);
        lineRepository.flush();
        t.setStatus(TransactionStatus.IMPORTED.name());
        transactionRepository.save(t);
    }

    @Transactional
    public BankReconciliation complete(Long id, Long versionNo) {
        BankReconciliation rec = open(id);
        rec.assertVersion(versionNo);
        int open = unmatched(rec).size();
        if (open > 0) {
            throw new IllegalStateException(open + " statement line(s) up to " + rec.getStatementDate() + " are not matched yet.");
        }
        BigDecimal matched = nz(lineRepository.sumMatched(id)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal expected = rec.getOpeningBalance().add(matched);
        if (expected.compareTo(rec.getClosingBalance()) != 0) {
            throw new IllegalStateException("Opening " + rec.getOpeningBalance() + " + matched " + matched + " = " + expected
                    + ", but the statement closes at " + rec.getClosingBalance() + " - a line is missing or the balances are wrong.");
        }
        for (ReconciliationLine l : lineRepository.findByReconciliation(id)) {
            BankTransaction t = transactionRepository.lockById(l.getTransaction().getId()).orElseThrow();
            t.setStatus(TransactionStatus.RECONCILED.name());
            transactionRepository.save(t);
        }
        rec.setStatus(ReconciliationStatus.COMPLETED.name());
        return repository.save(rec);
    }

    @Transactional
    public void delete(Long id) {
        BankReconciliation rec = open(id);
        if (!lineRepository.findByReconciliation(id).isEmpty()) {
            throw new IllegalStateException("Remove the matches first.");
        }
        repository.delete(rec);
    }

    private ReconciliationLine matchLocked(BankReconciliation rec, BankTransaction t, JournalLineRef jl) {
        ReconciliationLine l = new ReconciliationLine();
        l.setReconciliation(rec);
        l.setTransaction(t);
        l.setJournalLine(jl);
        l.setMatchedAmount(t.getAmount());
        lineRepository.saveAndFlush(l);
        t.setStatus(TransactionStatus.MATCHED.name());
        transactionRepository.save(t);
        return l;
    }

    private BankReconciliation open(Long id) {
        BankReconciliation rec = repository.lockById(id).orElseThrow(() -> new NotFoundException("Reconciliation " + id));
        if (!rec.is(ReconciliationStatus.OPEN)) {
            throw new IllegalStateException("The reconciliation of " + rec.getStatementDate() + " is COMPLETED.");
        }
        return rec;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
