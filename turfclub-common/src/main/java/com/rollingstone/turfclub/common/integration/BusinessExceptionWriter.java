package com.rollingstone.turfclub.common.integration;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.security.ActorContext;

/** Raises a row in audit_compliance.business_exception (shown in core's Business Exceptions queue). */
@Service
public class BusinessExceptionWriter {

    public enum Severity { INFO, WARNING, ERROR, CRITICAL }

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final TurfClubProperties properties;

    public BusinessExceptionWriter(JdbcTemplate jdbc, ObjectMapper objectMapper, TurfClubProperties properties) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void raise(String entityRef, String exceptionCode, Severity severity, Map<String, ?> details) {
        String json;
        try {
            json = objectMapper.writeValueAsString(details == null ? Map.of() : details);
        } catch (JsonProcessingException ex) {
            json = "{}";
        }
        String actor = ActorContext.currentActor();
        jdbc.update("INSERT INTO audit_compliance.business_exception (source_module, entity_ref, exception_code, severity, "
                + "details, created_by, updated_by) VALUES (?, ?, ?, ?, CAST(? AS JSON), ?, ?)",
                properties.getModule().getCode(), truncate(entityRef, 120), truncate(exceptionCode, 80), severity.name(),
                json, actor, actor);
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
