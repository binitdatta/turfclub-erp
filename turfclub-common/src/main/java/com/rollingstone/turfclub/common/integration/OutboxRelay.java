package com.rollingstone.turfclub.common.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.integration.ServiceClientConfiguration.ServiceTokenProvider;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.RequestIdFilter;

/**
 * Delivers this module's PENDING accounting events to finance-gl-service.
 * Each event is processed in its own transaction holding a row lock (FOR UPDATE SKIP LOCKED), so several
 * instances of a service can run the relay safely. Failures back off exponentially (30s .. 1h);
 * after max-attempts the event becomes FAILED and a business exception is raised for the finance team.
 */
@Component
@ConditionalOnProperty(prefix = "turfclub.outbox", name = "relay-enabled", havingValue = "true")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final TurfClubProperties properties;
    private final ServiceTokenProvider tokenProvider;
    private final BusinessExceptionWriter exceptionWriter;
    private final RestClient restClient;

    public OutboxRelay(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, TurfClubProperties properties,
                       ServiceTokenProvider tokenProvider, BusinessExceptionWriter exceptionWriter,
                       RestClient.Builder restClientBuilder) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.tokenProvider = tokenProvider;
        this.exceptionWriter = exceptionWriter;
        this.restClient = restClientBuilder.baseUrl(properties.getOutbox().getGlUrl()).build();
    }

    @Scheduled(initialDelayString = "${turfclub.outbox.initial-delay-ms:15000}",
               fixedDelayString = "${turfclub.outbox.poll-ms:5000}")
    public void relay() {
        String module = properties.getModule().getCode();
        ActorContext.runAs("system:outbox-" + module.toLowerCase(), () -> {
            List<Long> ids = jdbc.queryForList("SELECT id FROM integration.accounting_event_outbox "
                    + "WHERE source_module = ? AND status IN ('PENDING','SENT') AND next_attempt_at <= UTC_TIMESTAMP(6) "
                    + "ORDER BY id LIMIT ?", Long.class, module, properties.getOutbox().getBatchSize());
            for (Long id : ids) {
                try {
                    tx.executeWithoutResult(status -> deliver(id));
                } catch (RuntimeException ex) {
                    log.warn("Outbox event {} could not be processed: {}", id, ex.getMessage());
                }
            }
        });
    }

    private void deliver(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, event_uuid, entity_id, source_module, event_code, "
                + "source_reference, event_date, currency, amount, party_id, description, debit_account_code, credit_account_code, attempts "
                + "FROM integration.accounting_event_outbox WHERE id = ? AND status IN ('PENDING','SENT') "
                + "FOR UPDATE SKIP LOCKED", id);
        if (rows.isEmpty()) {
            return; // taken by another instance or already done
        }
        Map<String, Object> row = rows.get(0);
        AccountingEventRequest request = new AccountingEventRequest(
                (String) row.get("event_uuid"),
                ((Number) row.get("entity_id")).longValue(),
                (String) row.get("source_module"),
                (String) row.get("event_code"),
                (String) row.get("source_reference"),
                toLocalDate(row.get("event_date")),
                (String) row.get("currency"),
                (BigDecimal) row.get("amount"),
                row.get("party_id") == null ? null : ((Number) row.get("party_id")).longValue(),
                (String) row.get("description"),
                (String) row.get("debit_account_code"),
                (String) row.get("credit_account_code"));
        int attempts = ((Number) row.get("attempts")).intValue() + 1;
        try {
            AccountingEventResult result = restClient.post()
                    .uri("/api/v1/accounting-events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> {
                        h.setBearerAuth(tokenProvider.token());
                        h.set(RequestIdFilter.HEADER, "outbox-" + request.eventUuid());
                    })
                    .body(request)
                    .retrieve()
                    .body(AccountingEventResult.class);
            jdbc.update("UPDATE integration.accounting_event_outbox SET status = 'POSTED', attempts = ?, journal_id = ?, "
                    + "last_error = NULL, updated_by = ? WHERE id = ?",
                    attempts, result == null ? null : result.journalId(), ActorContext.currentActor(), id);
            log.info("Outbox event {} {} posted as journal {}", id, request.sourceReference(),
                    result == null ? "?" : result.journalNo());
        } catch (RestClientResponseException ex) {
            fail(id, request, attempts, ex.getStatusCode().value() + " " + ex.getResponseBodyAsString());
        } catch (RuntimeException ex) {
            fail(id, request, attempts, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private void fail(Long id, AccountingEventRequest request, int attempts, String error) {
        String message = error == null ? "unknown error" : (error.length() > 1000 ? error.substring(0, 1000) : error);
        if (attempts >= properties.getOutbox().getMaxAttempts()) {
            jdbc.update("UPDATE integration.accounting_event_outbox SET status = 'FAILED', attempts = ?, last_error = ?, "
                    + "updated_by = ? WHERE id = ?", attempts, message, ActorContext.currentActor(), id);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("outboxId", id);
            details.put("eventCode", request.eventCode());
            details.put("amount", request.amount());
            details.put("error", message);
            exceptionWriter.raise(request.sourceReference(), "GL_POSTING_FAILED", BusinessExceptionWriter.Severity.ERROR, details);
            log.error("Outbox event {} FAILED after {} attempts: {}", id, attempts, message);
        } else {
            long delaySeconds = Math.min(3600L, 30L * (1L << Math.min(attempts - 1, 7)));
            jdbc.update("UPDATE integration.accounting_event_outbox SET attempts = ?, last_error = ?, "
                    + "next_attempt_at = UTC_TIMESTAMP(6) + INTERVAL ? SECOND, updated_by = ? WHERE id = ?",
                    attempts, message, delaySeconds, ActorContext.currentActor(), id);
            log.warn("Outbox event {} attempt {} failed, retry in {}s: {}", id, attempts, delaySeconds, message);
        }
    }

    private static LocalDate toLocalDate(Object value) {
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return LocalDate.parse(String.valueOf(value));
    }
}
