package com.novabank.shared.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;

class KeycloakRolesTest {

    @Test
    void shouldMapKnownRealmRolesOnly() {
        Map<String, Object> claims = Map.of("realm_access",
                Map.of("roles", List.of("CUSTOMER", "offline_access", "default-roles-ebank")));
        assertThat(KeycloakRoles.fromClaims(claims)).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void AC3_shouldMapIdTokenRolesAtWebLogin() {
        OidcIdToken idToken = OidcIdToken.withTokenValue("id").subject("alice-id")
                .claim("realm_access", Map.of("roles", List.of("CUSTOMER", "offline_access"))).build();
        assertThat(new OidcClientConfiguration().keycloakAuthoritiesMapper()
                .mapAuthorities(List.of(new OidcUserAuthority(idToken))))
                .extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void shouldGrantNothingWhenClaimIsMissingOrMalformed() {
        assertThat(KeycloakRoles.fromClaims(Map.of())).isEmpty();
        assertThat(KeycloakRoles.fromClaims(Map.of("realm_access", "ADMIN"))).isEmpty();
        assertThat(KeycloakRoles.fromClaims(Map.of("realm_access", Map.of("roles", "ADMIN")))).isEmpty();
    }
}
