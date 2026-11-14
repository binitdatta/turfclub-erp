package com.rollingstone.turfclub.common.identity;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Just-in-time provisioning of identity_security.app_user on every successful login (any service).
 * The LOGIN_SUCCESS security event is written in its own transaction first, so it is kept even if
 * two services race to insert the same new user (the loser's unique-key error is logged by the caller).
 */
@Service
public class UserProvisioningService {

    private static final String IDP = "keycloak";

    private final AppUserRepository appUserRepository;
    private final SecurityEventService securityEventService;

    public UserProvisioningService(AppUserRepository appUserRepository, SecurityEventService securityEventService) {
        this.appUserRepository = appUserRepository;
        this.securityEventService = securityEventService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordLogin(OidcUser oidcUser, String clientIp) {
        String username = oidcUser.getPreferredUsername() != null ? oidcUser.getPreferredUsername() : oidcUser.getSubject();
        securityEventService.record(username, "LOGIN_SUCCESS", "oidc-login", "SUCCESS", clientIp, null);

        AppUser user = appUserRepository.findByUsername(username).orElseGet(AppUser::new);
        if (user.isNew()) {
            user.setUsername(username);
            user.setEnabled(Boolean.TRUE);
        }
        user.setExternalSubject(oidcUser.getSubject());
        user.setIdentityProvider(IDP);
        user.setLastLoginAt(LocalDateTime.now(ZoneOffset.UTC));
        appUserRepository.save(user);
    }
}
