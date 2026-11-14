package com.rollingstone.turfclub.common.identity;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.security.ActorContext;

@Service
public class SecurityEventService {

    private final SecurityEventRepository repository;
    private final TurfClubProperties properties;
    private final ObjectMapper objectMapper;

    public SecurityEventService(SecurityEventRepository repository, TurfClubProperties properties,
                                ObjectMapper objectMapper) {
        this.repository = repository;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String actor, String eventType, String resource, String outcome, String clientIp, String message) {
        SecurityEvent event = new SecurityEvent();
        event.setActor(actor == null ? ActorContext.currentActor() : actor);
        event.setEventType(eventType);
        event.setResource(truncate(resource, 200));
        event.setOutcome(outcome);
        event.setClientIp(truncate(clientIp, 45));
        event.setRequestId(ActorContext.currentRequestId());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("module", properties.getModule().getCode());
        if (message != null) {
            details.put("message", truncate(message, 500));
        }
        event.setDetails(toJson(details));
        repository.save(event);
    }

    private String toJson(Map<String, Object> details) {
        try {
            return objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
