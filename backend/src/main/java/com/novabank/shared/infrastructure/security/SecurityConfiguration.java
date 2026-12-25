package com.novabank.shared.infrastructure.security;

import jakarta.servlet.DispatcherType;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientPropertiesMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.SupplierClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Deux chaînes (ADR-0004) : resource server JWT pour mobile/MCP, BFF à session pour le web. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    private static final String LOGIN_URL = "/oauth2/authorization/keycloak";
    private static final RequestMatcher API = PathPatternRequestMatcher.withDefaults().matcher("/api/**");

    private final HandlerExceptionResolver errors;

    /** Délègue les 401/403 des filtres au GlobalExceptionHandler, pour un format d'erreur unique. */
    SecurityConfiguration(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
        this.errors = errors;
    }

    @Bean
    @Order(1)
    SecurityFilterChain bearerApi(HttpSecurity http) throws Exception {
        BearerTokenAuthenticationEntryPoint challenge = new BearerTokenAuthenticationEntryPoint();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> KeycloakRoles.fromClaims(jwt.getClaims()));
        return http
                .securityMatcher(request -> API.matches(request) && hasBearerToken(
                        request.getHeader(HttpHeaders.AUTHORIZATION)))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Pas de cookie sur cette chaîne, donc pas de risque CSRF.
                .csrf(csrf -> csrf.disable())
                .oauth2ResourceServer(server -> server
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint((request, response, ex) -> {
                            challenge.commence(request, response, ex);
                            errors.resolveException(request, response, null, ex);
                        }))
                .exceptionHandling(handling -> handling.accessDeniedHandler(
                        (request, response, ex) -> errors.resolveException(request, response, null, ex)))
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain bff(HttpSecurity http, ClientRegistrationRepository registrations, WebProperties web)
            throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.spa())
                // Sans cela, un 401 sur /api/v1/me serait rejoué comme page d'arrivée après le login.
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .oauth2Login(login -> login
                        .loginPage(LOGIN_URL)
                        .successHandler(new SimpleUrlAuthenticationSuccessHandler(web.baseUrl() + "/dashboard"))
                        .failureUrl(web.baseUrl() + "/?error=login"))
                .logout(logout -> logout.logoutSuccessHandler(keycloakLogout(registrations, web)))
                .exceptionHandling(handling -> handling
                        .defaultAuthenticationEntryPointFor(
                                (request, response, ex) -> errors.resolveException(request, response, null, ex), API)
                        .accessDeniedHandler(
                                (request, response, ex) -> errors.resolveException(request, response, null, ex)))
                .build();
    }

    /**
     * Découverte OIDC paresseuse : le backend démarre même si Keycloak n'est pas encore prêt,
     * et {@code end_session_endpoint} reste disponible pour le logout.
     */
    @Bean
    ClientRegistrationRepository clientRegistrationRepository(OAuth2ClientProperties properties) {
        return new SupplierClientRegistrationRepository(() -> new InMemoryClientRegistrationRepository(
                List.copyOf(new OAuth2ClientPropertiesMapper(properties).asClientRegistrations().values())));
    }

    @Bean
    GrantedAuthoritiesMapper keycloakAuthoritiesMapper() {
        return authorities -> authorities.stream()
                .filter(OidcUserAuthority.class::isInstance)
                .map(OidcUserAuthority.class::cast)
                .flatMap(authority -> KeycloakRoles.fromClaims(authority.getIdToken().getClaims()).stream())
                .collect(Collectors.toSet());
    }

    /**
     * Répond 202 + Location au lieu d'un 302 : un appel XHR ne peut pas suivre une redirection
     * vers une autre origine. Le front navigue lui-même vers cette URL pour fermer la session Keycloak.
     */
    private static OidcClientInitiatedLogoutSuccessHandler keycloakLogout(
            ClientRegistrationRepository registrations, WebProperties web) {
        OidcClientInitiatedLogoutSuccessHandler handler = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        handler.setPostLogoutRedirectUri(web.baseUrl() + "/");
        handler.setDefaultTargetUrl(web.baseUrl() + "/");
        handler.setRedirectStrategy((request, response, url) -> {
            response.setStatus(HttpStatus.ACCEPTED.value());
            response.setHeader(HttpHeaders.LOCATION, url);
        });
        return handler;
    }

    private static boolean hasBearerToken(String authorization) {
        return authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7);
    }
}
