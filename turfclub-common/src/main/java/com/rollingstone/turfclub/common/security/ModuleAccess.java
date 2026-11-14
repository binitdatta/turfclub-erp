package com.rollingstone.turfclub.common.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

import com.rollingstone.turfclub.common.config.TurfClubProperties;

/**
 * Role checks for templates and {@code @PreAuthorize}.
 * Thymeleaf:  {@code th:if="${@access.canManage()}"}
 * Java:       {@code @PreAuthorize("@access.isAdmin()")}
 */
@Component("access")
public class ModuleAccess {

    private final TurfClubProperties properties;

    public ModuleAccess(TurfClubProperties properties) {
        this.properties = properties;
    }

    public boolean canView() {
        return hasRole(properties.viewRole());
    }

    public boolean canManage() {
        return hasRole(properties.manageRole());
    }

    public boolean isAdmin() {
        return hasRole("TC_ADMIN");
    }

    public boolean isAuditorOrAdmin() {
        return hasRole("TC_ADMIN") || hasRole("TC_AUDITOR");
    }

    public boolean canViewModule(String moduleCode) {
        return hasRole(moduleCode + "_VIEW");
    }

    public boolean hasRole(String role) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return false;
        }
        String wanted = role.startsWith("ROLE_") ? role : "ROLE_" + role;
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (wanted.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /** Full name from the ID token, falling back to the username. */
    public String displayName() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return "Guest";
        }
        if (authentication.getPrincipal() instanceof OidcUser oidcUser && oidcUser.getFullName() != null) {
            return oidcUser.getFullName();
        }
        return authentication.getName();
    }
}
