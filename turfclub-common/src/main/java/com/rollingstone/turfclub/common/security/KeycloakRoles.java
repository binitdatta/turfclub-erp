package com.rollingstone.turfclub.common.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Converts Keycloak realm roles into Spring authorities.
 * The realm adds a flat "roles" claim (composites expanded) to ID, access and userinfo tokens;
 * "realm_access.roles" is read as a fallback. CORE_VIEW becomes ROLE_CORE_VIEW.
 */
public final class KeycloakRoles {

    public static final String ROLES_CLAIM = "roles";

    private KeycloakRoles() {
    }

    public static Set<GrantedAuthority> fromClaims(Map<String, Object> claims) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        if (claims == null) {
            return authorities;
        }
        addAll(authorities, claims.get(ROLES_CLAIM));
        Object realmAccess = claims.get("realm_access");
        if (realmAccess instanceof Map<?, ?> realmMap) {
            addAll(authorities, realmMap.get("roles"));
        }
        return authorities;
    }

    private static void addAll(Set<GrantedAuthority> target, Object roles) {
        if (roles instanceof Collection<?> collection) {
            for (Object role : collection) {
                if (role != null && !role.toString().isBlank()) {
                    target.add(new SimpleGrantedAuthority("ROLE_" + role.toString().trim()));
                }
            }
        }
    }
}
