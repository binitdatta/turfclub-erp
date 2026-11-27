package com.rollingstone.turfclub.treasury.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.treasury.domain.BankReconciliation;
import com.rollingstone.turfclub.treasury.domain.BankTransaction;
import com.rollingstone.turfclub.treasury.domain.JournalLineRef;
import com.rollingstone.turfclub.treasury.domain.ReconciliationLine;
import com.rollingstone.turfclub.treasury.service.ReconciliationService;
import com.rollingstone.turfclub.treasury.service.ReconciliationService.Summary;
import com.rollingstone.turfclub.treasury.service.StatementService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Bank reconciliation for treasury (used by Theo, the AI Treasury Reconciler).
 * <ul>
 *   <li>GET /api/v1/reconciliations - every reconciliation with its bank account and summary. SVC_READ or TREASURY_VIEW.</li>
 *   <li>GET /api/v1/reconciliations/{id}/worklist - the unmatched statement lines up to the statement date, each with
 *       the GL lines that could match it (same amount, inside the match window, not used elsewhere). SVC_READ or TREASURY_VIEW.</li>
 *   <li>POST /api/v1/reconciliations/{id}/matches - matches one statement line to one GL line (amounts must agree,
 *       exactly as on the screen). Needs SVC_BANK_RECON or TREASURY_MANAGE.</li>
 *   <li>POST /api/v1/bank-transactions/{id}/post-to-gl - sends a bank charge / bank interest line without a GL entry
 *       to the GL (BANK_CHARGE / BANK_INTEREST). Needs SVC_BANK_RECON or TREASURY_MANAGE.</li>
 * </ul>
 * Completing a reconciliation stays a person's job on the screen.
 */
@RestController
@RequestMapping("/api/v1")
public class ReconciliationApiController {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationApiController.class);

    public record SummaryDto(BigDecimal opening, BigDecimal matched, BigDecimal expectedClosing, BigDecimal closing,
                             BigDecimal difference, BigDecimal glBalance, BigDecimal outstanding, BigDecimal bookDifference,
                             int unmatchedLines) {
        static SummaryDto of(Summary s) {
            return new SummaryDto(s.opening(), s.matched(), s.expectedClosing(), s.closing(), s.difference(), s.glBalance(),
                    s.outstanding(), s.bookDifference(), s.unmatchedLines());
        }
    }

    public record ReconciliationDto(Long id, Long bankAccountId, String bankAccount, String currency, String glAccount,
                                    LocalDate statementDate, String status, Long versionNo, SummaryDto summary) {
    }

    public record CandidateDto(Long journalLineId, Long journalId, String journalNo, LocalDate journalDate, String sourceModule,
                               String sourceReference, String description, BigDecimal amount, Long partyId) {
        static CandidateDto of(JournalLineRef l) {
            return new CandidateDto(l.getId(), l.getJournal().getId(), l.getJournal().getJournalNo(), l.getJournal().getJournalDate(),
                    l.getJournal().getSourceModule(), l.getJournal().getSourceReference(), l.getDescription(), l.getAmount(),
                    l.getPartyId());
        }
    }

    public record WorkItemDto(Long transactionId, LocalDate valueDate, String bankReference, String description, BigDecimal amount,
                              String status, String glReference, List<CandidateDto> candidates) {
    }

    public record WorklistDto(ReconciliationDto reconciliation, List<WorkItemDto> unmatched) {
    }

    public record MatchRequest(@NotNull(message = "bankTransactionId is required") Long bankTransactionId,
                               @NotNull(message = "journalLineId is required") Long journalLineId,
                               @NotBlank(message = "reason is required") @Size(max = 500) String reason) {
    }

    public record MatchDto(Long reconciliationId, Long transactionId, String bankReference, Long journalLineId, String journalNo,
                           BigDecimal matchedAmount, SummaryDto summary) {
    }

    public record PostToGlRequest(@NotBlank(message = "reason is required") @Size(max = 500) String reason) {
    }

    public record PostToGlDto(Long transactionId, String bankReference, BigDecimal amount, String eventType, String glReference) {
    }

    private final ReconciliationService reconciliations;
    private final StatementService statements;

    public ReconciliationApiController(ReconciliationService reconciliations, StatementService statements) {
        this.reconciliations = reconciliations;
        this.statements = statements;
    }

    @GetMapping("/reconciliations")
    @Transactional(readOnly = true)
    public List<ReconciliationDto> reconciliations() {
        return reconciliations.all().stream().map(this::dto).toList();
    }

    @GetMapping("/reconciliations/{id}/worklist")
    @Transactional(readOnly = true)
    public WorklistDto worklist(@PathVariable("id") Long id) {
        BankReconciliation rec = reconciliations.get(id);
        List<WorkItemDto> items = reconciliations.unmatched(rec).stream()
                .map(t -> new WorkItemDto(t.getId(), t.getValueDate(), t.getBankReference(), t.getDescription(), t.getAmount(),
                        t.getStatus(), t.getGlReference(), reconciliations.candidates(rec, t).stream().map(CandidateDto::of).toList()))
                .toList();
        return new WorklistDto(dto(rec), items);
    }

    @PostMapping("/reconciliations/{id}/matches")
    @PreAuthorize("hasAnyRole('SVC_BANK_RECON', 'TREASURY_MANAGE')")
    @Transactional
    public MatchDto match(@PathVariable("id") Long id, @Valid @RequestBody MatchRequest request) {
        log.info("Reconciliation {} match statement line {} to GL line {} by {}: {}", id, request.bankTransactionId(),
                request.journalLineId(), ActorContext.currentActor(), request.reason());
        ReconciliationLine line = reconciliations.match(id, request.bankTransactionId(), request.journalLineId());
        BankReconciliation rec = reconciliations.get(id);
        return new MatchDto(id, line.getTransaction().getId(), line.getTransaction().getBankReference(), line.getJournalLine().getId(),
                line.getJournalLine().getJournal().getJournalNo(), line.getMatchedAmount(), SummaryDto.of(reconciliations.summary(rec)));
    }

    @PostMapping("/bank-transactions/{id}/post-to-gl")
    @PreAuthorize("hasAnyRole('SVC_BANK_RECON', 'TREASURY_MANAGE')")
    @Transactional
    public PostToGlDto postToGl(@PathVariable("id") Long id, @Valid @RequestBody PostToGlRequest request) {
        log.info("Bank transaction {} post to GL by {}: {}", id, ActorContext.currentActor(), request.reason());
        String type = statements.postToGl(id);
        BankTransaction t = statements.get(id);
        return new PostToGlDto(t.getId(), t.getBankReference(), t.getAmount(), type, t.getGlReference());
    }

    private ReconciliationDto dto(BankReconciliation rec) {
        return new ReconciliationDto(rec.getId(), rec.getBankAccount().getId(), rec.getBankAccount().getLabel(),
                rec.getBankAccount().getCurrency(), rec.getBankAccount().getGlAccount().getAccountCode(), rec.getStatementDate(),
                rec.getStatus(), rec.getVersionNo(), SummaryDto.of(reconciliations.summary(rec)));
    }
}
