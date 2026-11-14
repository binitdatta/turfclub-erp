package com.rollingstone.turfclub.common.integration;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.rollingstone.turfclub.common.config.TurfClubProperties;
import com.rollingstone.turfclub.common.integration.ServiceClientConfiguration.ServiceTokenProvider;
import com.rollingstone.turfclub.common.security.ActorContext;
import com.rollingstone.turfclub.common.web.RequestIdFilter;

/**
 * Calls another Turf Club service's REST API with this service's client-credentials token
 * (registration "svc"). The target's base URL comes from the shared module registry
 * (turfclub.modules[n].url), so {@code get("HORSE", "/api/v1/horses/3/eligibility?date=2026-11-07", Eligibility.class)}
 * goes to horse-registry-service.
 * <p>
 * Failures become {@link ServiceCallException} (an IllegalStateException), which every UI controller
 * already shows as a friendly error: "Horse Registry is not reachable ..." or the target's 404/422 message.
 */
@Component
@ConditionalOnProperty(prefix = "turfclub.outbox", name = "relay-enabled", havingValue = "true")
public class ServiceApiClient {

    private static final Logger log = LoggerFactory.getLogger(ServiceApiClient.class);

    /** A call to another service failed; the message is suitable for end users. */
    public static class ServiceCallException extends IllegalStateException {
        private final int status;

        public ServiceCallException(String message, int status) {
            super(message);
            this.status = status;
        }

        /** HTTP status of the target's answer, or 0 when it could not be reached. */
        public int getStatus() {
            return status;
        }

        public boolean isNotFound() {
            return status == HttpStatus.NOT_FOUND.value();
        }
    }

    private final RestClient restClient;
    private final ServiceTokenProvider tokens;
    private final TurfClubProperties properties;

    public ServiceApiClient(RestClient.Builder builder, ServiceTokenProvider tokens, TurfClubProperties properties) {
        this.restClient = builder.build();
        this.tokens = tokens;
        this.properties = properties;
    }

    /** GET {base url of moduleCode}{pathAndQuery} and map the JSON body to {@code type}. */
    public <T> T get(String moduleCode, String pathAndQuery, Class<T> type) {
        TurfClubProperties.Module module = module(moduleCode);
        String url = trimSlash(module.getUrl()) + pathAndQuery;
        try {
            return restClient.get()
                    .uri(URI.create(url))
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        String requestId = ActorContext.currentRequestId();
                        if (requestId != null) {
                            h.set(RequestIdFilter.HEADER, requestId);
                        }
                    })
                    .retrieve()
                    .body(type);
        } catch (RestClientResponseException ex) {
            log.warn("GET {} -> {} {}", url, ex.getStatusCode().value(), ex.getResponseBodyAsString());
            throw new ServiceCallException(module.getName() + " answered " + ex.getStatusCode().value() + ": "
                    + detail(ex.getResponseBodyAsString()), ex.getStatusCode().value());
        } catch (RestClientException | IllegalStateException ex) {
            log.warn("GET {} failed: {}", url, ex.getMessage());
            throw new ServiceCallException(module.getName() + " is not reachable at " + module.getUrl()
                    + " - is the service running? (" + ex.getClass().getSimpleName() + ")", 0);
        }
    }

    /**
     * POST {base url of moduleCode}{path} with a JSON body (Stage 5: prizes tells wagering a ticket was paid).
     * The target decides what this service account may do.
     */
    public <T> T post(String moduleCode, String path, Object body, Class<T> type) {
        TurfClubProperties.Module module = module(moduleCode);
        String url = trimSlash(module.getUrl()) + path;
        try {
            return restClient.post()
                    .uri(URI.create(url))
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        String requestId = ActorContext.currentRequestId();
                        if (requestId != null) {
                            h.set(RequestIdFilter.HEADER, requestId);
                        }
                    })
                    .body(body)
                    .retrieve()
                    .body(type);
        } catch (RestClientResponseException ex) {
            log.warn("POST {} -> {} {}", url, ex.getStatusCode().value(), ex.getResponseBodyAsString());
            throw new ServiceCallException(module.getName() + " answered " + ex.getStatusCode().value() + ": "
                    + detail(ex.getResponseBodyAsString()), ex.getStatusCode().value());
        } catch (RestClientException | IllegalStateException ex) {
            log.warn("POST {} failed: {}", url, ex.getMessage());
            throw new ServiceCallException(module.getName() + " is not reachable at " + module.getUrl()
                    + " - is the service running? (" + ex.getClass().getSimpleName() + ")", 0);
        }
    }

    private TurfClubProperties.Module module(String code) {
        for (TurfClubProperties.Module m : properties.getModules()) {
            if (m.getCode().equalsIgnoreCase(code) && m.getUrl() != null) {
                return m;
            }
        }
        throw new ServiceCallException("No URL configured for module " + code + " (turfclub.modules)", 0);
    }

    private static String trimSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Pulls "detail" out of a problem+json body when present. */
    private static String detail(String body) {
        if (body == null || body.isBlank()) {
            return "no details";
        }
        int i = body.indexOf("\"detail\"");
        if (i >= 0) {
            int start = body.indexOf('"', body.indexOf(':', i) + 1);
            int end = start < 0 ? -1 : body.indexOf('"', start + 1);
            if (start >= 0 && end > start) {
                return body.substring(start + 1, end);
            }
        }
        return body.length() > 200 ? body.substring(0, 200) + "..." : body;
    }
}
