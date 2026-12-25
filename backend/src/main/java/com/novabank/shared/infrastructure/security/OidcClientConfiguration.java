package com.novabank.shared.infrastructure.security;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientProperties;
import org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientPropertiesMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.SupplierClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;

/** Séparée de SecurityConfiguration : Spring MVC a besoin de ces beans pendant que celle-ci se construit. */
@Configuration(proxyBeanMethods = false)
class OidcClientConfiguration {

    /**
     * Découverte OIDC paresseuse : le backend démarre même si Keycloak n'est pas encore prêt,
     * et {@code end_session_endpoint} reste disponible pour le logout.
     */
    @Bean
    ClientRegistrationRepository clientRegistrationRepository(OAuth2ClientProperties properties) {
        return new SupplierClientRegistrationRepository(() -> new InMemoryClientRegistrationRepository(
                List.copyOf(new OAuth2ClientPropertiesMapper(properties).asClientRegistrations().values())));
    }

    /** Tokens liés à la session Redis : ils disparaissent au logout, au lieu de rester en mémoire du processus. */
    @Bean
    OAuth2AuthorizedClientRepository authorizedClientRepository() {
        return new HttpSessionOAuth2AuthorizedClientRepository();
    }

    @Bean
    GrantedAuthoritiesMapper keycloakAuthoritiesMapper() {
        return authorities -> authorities.stream()
                .filter(OidcUserAuthority.class::isInstance)
                .map(OidcUserAuthority.class::cast)
                .flatMap(authority -> KeycloakRoles.fromClaims(authority.getIdToken().getClaims()).stream())
                .collect(Collectors.toSet());
    }
}
