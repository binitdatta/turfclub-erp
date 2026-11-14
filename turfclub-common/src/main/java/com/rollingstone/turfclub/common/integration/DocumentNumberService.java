package com.rollingstone.turfclub.common.integration;

import java.time.LocalDate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.security.ActorContext;

/**
 * Document numbers per legal entity, prefix and year: JNL-2026-000001, PO-2026-000042 ...
 * Backed by integration.document_sequence with a row lock; runs in its own short transaction so
 * the lock is released immediately (a rolled-back business transaction leaves a gap).
 */
@Service
public class DocumentNumberService {

    private final JdbcTemplate jdbc;

    public DocumentNumberService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String next(Long entityId, String prefix, LocalDate documentDate) {
        int year = (documentDate == null ? LocalDate.now() : documentDate).getYear();
        String code = prefix + "-" + year;
        String actor = ActorContext.currentActor();
        jdbc.update("INSERT INTO integration.document_sequence (entity_id, sequence_code, next_value, created_by, updated_by) "
                + "VALUES (?, ?, 1, ?, ?) ON DUPLICATE KEY UPDATE sequence_code = sequence_code",
                entityId, code, actor, actor);
        Long value = jdbc.queryForObject("SELECT next_value FROM integration.document_sequence "
                + "WHERE entity_id = ? AND sequence_code = ? FOR UPDATE", Long.class, entityId, code);
        jdbc.update("UPDATE integration.document_sequence SET next_value = next_value + 1, updated_by = ? "
                + "WHERE entity_id = ? AND sequence_code = ?", actor, entityId, code);
        return String.format("%s-%06d", code, value);
    }
}
