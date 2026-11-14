package com.rollingstone.turfclub.gl.service;

import java.sql.CallableStatement;
import java.sql.Types;
import java.time.LocalDate;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.integration.DocumentNumberService;
import com.rollingstone.turfclub.common.security.ActorContext;

/**
 * Calls financial_gl.post_journal / reverse_journal.
 * Both procedures run their own START TRANSACTION ... COMMIT, which in MySQL implicitly commits any
 * transaction already open on the connection. They are therefore always called with
 * Propagation.NOT_SUPPORTED: a fresh auto-commit connection that carries nothing else.
 */
@Service
public class JournalPostingService {

    private final JdbcTemplate jdbc;
    private final DocumentNumberService numbers;

    public JournalPostingService(JdbcTemplate jdbc, DocumentNumberService numbers) {
        this.jdbc = jdbc;
        this.numbers = numbers;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void post(Long journalId) {
        jdbc.update("CALL financial_gl.post_journal(?, ?)", journalId, ActorContext.currentActor());
    }

    /** Creates and posts the mirror journal, marks the original REVERSED; returns the reversal's id. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Long reverse(Long journalId, Long entityId, LocalDate reversalDate) {
        String journalNo = numbers.next(entityId, "REV", reversalDate);
        String actor = ActorContext.currentActor();
        return jdbc.execute((ConnectionCallback<Long>) connection -> {
            try (CallableStatement call = connection.prepareCall("{call financial_gl.reverse_journal(?, ?, ?, ?, ?)}")) {
                call.setLong(1, journalId);
                call.setObject(2, reversalDate);
                call.setString(3, journalNo);
                call.setString(4, actor);
                call.registerOutParameter(5, Types.BIGINT);
                call.execute();
                return call.getLong(5);
            }
        });
    }
}
