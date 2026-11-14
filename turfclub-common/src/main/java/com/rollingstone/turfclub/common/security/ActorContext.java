package com.rollingstone.turfclub.common.security;

import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who is doing the current unit of work. Feeds created_by / updated_by and the MySQL session
 * variables {@code @app_actor} / {@code @request_id} read by the audit and version triggers.
 */
public final class ActorContext {

    public static final String MDC_REQUEST_ID = "requestId";
    private static final ThreadLocal<String> SYSTEM_ACTOR = new ThreadLocal<>();

    private ActorContext() {
    }

    public static String currentActor() {
        String system = SYSTEM_ACTOR.get();
        if (system != null) {
            return system;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return truncate(authentication.getName());
        }
        return "system";
    }

    public static String currentRequestId() {
        String requestId = MDC.get(MDC_REQUEST_ID);
        return requestId == null ? "no-request" : requestId;
    }

    /** Run background work (schedulers, relays) under a named system actor. */
    public static void runAs(String systemActor, Runnable work) {
        String previous = SYSTEM_ACTOR.get();
        SYSTEM_ACTOR.set(truncate(systemActor));
        try {
            work.run();
        } finally {
            if (previous == null) {
                SYSTEM_ACTOR.remove();
            } else {
                SYSTEM_ACTOR.set(previous);
            }
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return "system";
        }
        return value.length() > 128 ? value.substring(0, 128) : value;
    }
}
