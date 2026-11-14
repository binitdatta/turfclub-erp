package com.rollingstone.turfclub.core.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollingstone.turfclub.common.identity.SecurityEvent;
import com.rollingstone.turfclub.common.identity.SecurityEventRepository;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.core.domain.AuditEvent;
import com.rollingstone.turfclub.core.domain.BusinessExceptionRecord;
import com.rollingstone.turfclub.core.repository.AuditEventRepository;
import com.rollingstone.turfclub.core.repository.BusinessExceptionRepository;

/** Read side of audit_compliance: trigger-written audit trail, security events, business exceptions. */
@Service
@Transactional(readOnly = true)
public class AuditService {

    /** One row of the before/after comparison on the audit detail page. */
    public record FieldChange(String field, String before, String after, boolean changed) {
    }

    private final AuditEventRepository auditRepository;
    private final SecurityEventRepository securityRepository;
    private final BusinessExceptionRepository exceptionRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditEventRepository auditRepository, SecurityEventRepository securityRepository,
                        BusinessExceptionRepository exceptionRepository, ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.securityRepository = securityRepository;
        this.exceptionRepository = exceptionRepository;
        this.objectMapper = objectMapper;
    }

    public Page<AuditEvent> search(AuditFilter filter, Pageable pageable) {
        return auditRepository.findAll(spec(filter), pageable);
    }

    public List<AuditEvent> export(AuditFilter filter, Sort sort) {
        return auditRepository.findAll(spec(filter), sort);
    }

    public AuditEvent get(Long id) {
        return auditRepository.findById(id).orElseThrow(() -> new NotFoundException("Audit event " + id));
    }

    public List<AuditEvent> history(AuditEvent event) {
        return auditRepository.findHistory(event.getSchemaName(), event.getTableName(), event.getRecordId());
    }

    public List<String> schemas() {
        return auditRepository.findSchemas();
    }

    public List<String> tables() {
        return auditRepository.findTables();
    }

    /** Field-by-field comparison of before_json and after_json. */
    public List<FieldChange> diff(AuditEvent event) {
        Map<String, String> before = flatten(event.getBeforeJson());
        Map<String, String> after = flatten(event.getAfterJson());
        Set<String> keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        List<FieldChange> changes = new ArrayList<>();
        for (String key : keys) {
            String b = before.get(key);
            String a = after.get(key);
            changes.add(new FieldChange(key, b, a, !Objects.equals(a, b)));
        }
        return changes;
    }

    public String pretty(String json) {
        if (json == null) {
            return "";
        }
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(objectMapper.readTree(json));
        } catch (Exception ex) {
            return json;
        }
    }

    public Page<SecurityEvent> securityEvents(String q, String eventType, LocalDate from, LocalDate to, Pageable pageable) {
        return securityRepository.findAll(securitySpec(q, eventType, from, to), pageable);
    }

    public List<SecurityEvent> exportSecurityEvents(String q, String eventType, LocalDate from, LocalDate to, Sort sort) {
        return securityRepository.findAll(securitySpec(q, eventType, from, to), sort);
    }

    public Page<BusinessExceptionRecord> exceptions(String module, String severity, Boolean open, Pageable pageable) {
        return exceptionRepository.findAll(exceptionSpec(module, severity, open), pageable);
    }

    public List<BusinessExceptionRecord> exportExceptions(String module, String severity, Boolean open, Sort sort) {
        return exceptionRepository.findAll(exceptionSpec(module, severity, open), sort);
    }

    @Transactional
    public void resolveException(Long id) {
        BusinessExceptionRecord record = exceptionRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Business exception " + id));
        if (record.getResolvedAt() == null) {
            record.setResolvedAt(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
            exceptionRepository.save(record);
        }
    }

    private Specification<AuditEvent> spec(AuditFilter f) {
        return Specs.<AuditEvent>all()
                .and(Specs.equal("schemaName", f.getSchema()))
                .and(Specs.equal("tableName", f.getTable()))
                .and(Specs.equal("action", f.getAction()))
                .and(Specs.equal("recordId", f.getRecordId()))
                .and(Specs.containsAny(f.getActor(), "actor"))
                .and(Specs.containsAny(f.getRequestId(), "requestId"))
                .and(Specs.timestampBetweenDays("eventTime", f.getFrom(), f.getTo()));
    }

    private Specification<SecurityEvent> securitySpec(String q, String eventType, LocalDate from, LocalDate to) {
        return Specs.<SecurityEvent>all()
                .and(Specs.containsAny(q, "actor", "resource", "clientIp", "requestId"))
                .and(Specs.equal("eventType", eventType))
                .and(Specs.timestampBetweenDays("eventTime", from, to));
    }

    private Specification<BusinessExceptionRecord> exceptionSpec(String module, String severity, Boolean open) {
        return Specs.<BusinessExceptionRecord>all()
                .and(Specs.equal("sourceModule", module))
                .and(Specs.equal("severity", severity))
                .and(Specs.isNull("resolvedAt", open));
    }

    private Map<String, String> flatten(String json) {
        Map<String, String> map = new TreeMap<>();
        if (json == null || json.isBlank()) {
            return map;
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                JsonNode value = field.getValue();
                map.put(field.getKey(), value == null || value.isNull() ? null : (value.isValueNode() ? value.asText() : value.toString()));
            }
        } catch (Exception ex) {
            map.put("(raw)", json);
        }
        return map;
    }
}
