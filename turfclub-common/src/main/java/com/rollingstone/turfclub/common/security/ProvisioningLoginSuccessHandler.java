package com.rollingstone.turfclub.common.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.identity.UserProvisioningService;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * After a successful Keycloak login: upsert identity_security.app_user (just-in-time provisioning),
 * write a LOGIN_SUCCESS security event, then continue to the originally requested page.
 * Provisioning failures are logged and never block the login.
 */
@Component
public class ProvisioningLoginSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(ProvisioningLoginSuccessHandler.class);

    private final UserProvisioningService provisioningService;

    public ProvisioningLoginSuccessHandler(UserProvisioningService provisioningService) {
        this.provisioningService = provisioningService;
        setDefaultTargetUrl("/");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws ServletException, IOException {
        try {
            if (authentication.getPrincipal() instanceof OidcUser oidcUser) {
                provisioningService.recordLogin(oidcUser, request.getRemoteAddr());
            }
        } catch (RuntimeException ex) {
            log.warn("User provisioning failed for {}: {}", authentication.getName(), ex.getMessage());
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
