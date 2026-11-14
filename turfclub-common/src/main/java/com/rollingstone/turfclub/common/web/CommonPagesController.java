package com.rollingstone.turfclub.common.web;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Pages every service shares: access denied, logged out, login error, "my profile". */
@Controller
public class CommonPagesController {

    @GetMapping("/access-denied")
    public String accessDenied() {
        return "common/access-denied";
    }

    @GetMapping("/logged-out")
    public String loggedOut() {
        return "common/logged-out";
    }

    @GetMapping("/login-error")
    public String loginError() {
        return "common/login-error";
    }

    @GetMapping("/me")
    public String me(Authentication authentication, Model model) {
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring(5))
                .sorted()
                .toList();
        Map<String, Object> claims = new TreeMap<>();
        if (authentication.getPrincipal() instanceof OidcUser oidcUser) {
            for (String key : List.of("preferred_username", "name", "email", "sub", "iss", "auth_time", "exp")) {
                Object value = oidcUser.getClaims().get(key);
                if (value != null) {
                    claims.put(key, value);
                }
            }
        }
        model.addAttribute("roles", roles);
        model.addAttribute("claims", claims);
        return "common/me";
    }
}
