package com.rollingstone.turfclub.common.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.identity.SecurityEventService;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Records LOGIN_FAILURE in audit_compliance.security_event and shows /login-error (avoids redirect loops). */
@Component
public class AuditingLoginFailureHandler extends SimpleUrlAuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(AuditingLoginFailureHandler.class);

    private final SecurityEventService securityEventService;

    public AuditingLoginFailureHandler(SecurityEventService securityEventService) {
        super("/login-error");
        this.securityEventService = securityEventService;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        try {
            securityEventService.record(null, "LOGIN_FAILURE", request.getRequestURI(), "FAILURE",
                    request.getRemoteAddr(), exception.getMessage());
        } catch (RuntimeException ex) {
            log.warn("Could not record login failure: {}", ex.getMessage());
        }
        super.onAuthenticationFailure(request, response, exception);
    }
}
