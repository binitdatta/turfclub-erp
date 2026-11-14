package com.rollingstone.turfclub.common.integration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.security.ActorContext;

/**
 * Writes an accounting event to integration.accounting_event_outbox INSIDE the caller's business
 * transaction (Propagation.MANDATORY) - the business rows and the event commit or roll back together.
 * {@link OutboxRelay} delivers it to the GL afterwards.
 *
 * <pre>
 * publisher.publish(entityId, "GOODS_RECEIVED", "GRN-2026-000123", receiptDate, "USD", total, supplierPartyId,
 *                   "Goods receipt GRN-2026-000123");
 * </pre>
 */
@Service
public class AccountingEventPublisher {

    private final JdbcTemplate jdbc;
    private final TurfClubProperties properties;

    public AccountingEventPublisher(JdbcTemplate jdbc, TurfClubProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String publish(Long entityId, String eventCode, String sourceReference, LocalDate eventDate,
                          String currency, BigDecimal amount, Long partyId, String description) {
        return publish(entityId, eventCode, sourceReference, eventDate, currency, amount, partyId, description, null, null);
    }

    /**
     * Stage 8: the same, with the GL account codes that replace the posting rule's debit and / or credit account
     * (null keeps the rule's account), e.g. an AP invoice line to its expense account.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String publish(Long entityId, String eventCode, String sourceReference, LocalDate eventDate,
                          String currency, BigDecimal amount, Long partyId, String description,
                          String debitAccountCode, String creditAccountCode) {
        String uuid = UUID.randomUUID().toString();
        String actor = ActorContext.currentActor();
        jdbc.update("INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, "
                + "source_reference, event_date, currency, amount, party_id, description, debit_account_code, credit_account_code, "
                + "status, created_by, updated_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)",
                uuid, entityId, properties.getModule().getCode(), eventCode, sourceReference, eventDate, currency,
                amount, partyId, description, debitAccountCode, creditAccountCode, actor, actor);
        return uuid;
    }
}
