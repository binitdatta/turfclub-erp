package com.rollingstone.turfclub.common.security;

import java.util.HashSet;
import java.util.Set;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

import com.rollingstone.turfclub.common.config.TurfClubProperties;

/**
 * Two filter chains shared by every Turf Club service.
 *
 * <ol>
 *   <li><b>/api/**</b> - stateless OAuth2 resource server. Callers are other services using the
 *       client-credentials grant (or the chatbot). GET needs SVC_READ or the module VIEW role;
 *       writes are guarded per endpoint with {@code @PreAuthorize}.</li>
 *   <li><b>everything else</b> - Thymeleaf UI with OAuth2 login against the shared Keycloak realm
 *       using the PUBLIC client "turfclub-web" (Authorization Code + PKCE S256; Spring Security
 *       applies PKCE automatically because client-authentication-method is "none").
 *       GET needs MODULE_VIEW, any state-changing request needs MODULE_MANAGE.</li>
 * </ol>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class TurfClubSecurityConfig {

    public static final String REGISTRATION_ID = "keycloak";

    private final TurfClubProperties properties;
    private final ProvisioningLoginSuccessHandler loginSuccessHandler;
    private final AuditingLoginFailureHandler loginFailureHandler;

    public TurfClubSecurityConfig(TurfClubProperties properties,
                                  ProvisioningLoginSuccessHandler loginSuccessHandler,
                                  AuditingLoginFailureHandler loginFailureHandler) {
        this.properties = properties;
        this.loginSuccessHandler = loginSuccessHandler;
        this.loginFailureHandler = loginFailureHandler;
    }

    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
        String viewRole = properties.viewRole();
        http.securityMatcher("/api/**")
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/**").hasAnyRole("SVC_READ", viewRole)
                .anyRequest().authenticated())
            .oauth2ResourceServer(rs -> rs.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(csrf -> csrf.disable());
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain webSecurityFilterChain(HttpSecurity http,
                                                      ClientRegistrationRepository clientRegistrationRepository) throws Exception {
        String viewRole = properties.viewRole();
        String manageRole = properties.manageRole();
        // keep the saved-request redirect but drop Spring Security's "?continue" marker from the URL
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setMatchingRequestParameterName(null);
        http
            .requestCache(cache -> cache.requestCache(requestCache))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/img/**", "/favicon.ico", "/error",
                                 "/logged-out", "/login-error", "/oauth2/**", "/login/**",
                                 "/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/", "/access-denied", "/me").authenticated()
                .requestMatchers(HttpMethod.GET, "/**").hasRole(viewRole)
                .anyRequest().hasRole(manageRole))
            .oauth2Login(login -> login
                .loginPage("/oauth2/authorization/" + REGISTRATION_ID)
                .userInfoEndpoint(userInfo -> userInfo.userAuthoritiesMapper(keycloakAuthoritiesMapper()))
                .successHandler(loginSuccessHandler)
                .failureHandler(loginFailureHandler))
            .logout(logout -> logout
                .logoutSuccessHandler(oidcLogoutSuccessHandler(clientRegistrationRepository))
                .invalidateHttpSession(true)
                .clearAuthentication(true))
            .exceptionHandling(ex -> ex.accessDeniedPage("/access-denied"));
        return http.build();
    }

    private OidcClientInitiatedLogoutSuccessHandler oidcLogoutSuccessHandler(ClientRegistrationRepository repository) {
        OidcClientInitiatedLogoutSuccessHandler handler = new OidcClientInitiatedLogoutSuccessHandler(repository);
        handler.setPostLogoutRedirectUri("{baseUrl}/logged-out");
        return handler;
    }

    /** Maps the "roles" claim of the ID token / userinfo to ROLE_* authorities. */
    @Bean
    public GrantedAuthoritiesMapper keycloakAuthoritiesMapper() {
        return authorities -> {
            Set<GrantedAuthority> mapped = new HashSet<>(authorities);
            for (GrantedAuthority authority : authorities) {
                if (authority instanceof OidcUserAuthority oidc) {
                    mapped.addAll(KeycloakRoles.fromClaims(oidc.getIdToken().getClaims()));
                    if (oidc.getUserInfo() != null) {
                        mapped.addAll(KeycloakRoles.fromClaims(oidc.getUserInfo().getClaims()));
                    }
                } else if (authority instanceof OAuth2UserAuthority oauth2) {
                    mapped.addAll(KeycloakRoles.fromClaims(oauth2.getAttributes()));
                }
            }
            return mapped;
        };
    }

    /** Maps the "roles" claim of a bearer token (service accounts) to ROLE_* authorities. */
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> new HashSet<>(KeycloakRoles.fromClaims(jwt.getClaims())));
        converter.setPrincipalClaimName("preferred_username");
        return converter;
    }
}
