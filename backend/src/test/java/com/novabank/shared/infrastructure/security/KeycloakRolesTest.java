package com.novabank.shared.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

class KeycloakRolesTest {

    @Test
    void shouldMapKnownRealmRolesOnly() {
        Map<String, Object> claims = Map.of("realm_access",
                Map.of("roles", List.of("CUSTOMER", "offline_access", "default-roles-ebank")));
        assertThat(KeycloakRoles.fromClaims(claims)).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void shouldGrantNothingWhenClaimIsMissingOrMalformed() {
        assertThat(KeycloakRoles.fromClaims(Map.of())).isEmpty();
        assertThat(KeycloakRoles.fromClaims(Map.of("realm_access", "ADMIN"))).isEmpty();
        assertThat(KeycloakRoles.fromClaims(Map.of("realm_access", Map.of("roles", "ADMIN")))).isEmpty();
    }
}
