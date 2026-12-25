package com.novabank.shared.infrastructure.security;

import com.novabank.shared.api.Role;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Convertit {@code realm_access.roles} en {@code ROLE_*}, en ignorant les rôles techniques de Keycloak. */
final class KeycloakRoles {

    private KeycloakRoles() {
    }

    static List<GrantedAuthority> fromClaims(Map<String, Object> claims) {
        if (!(claims.get("realm_access") instanceof Map<?, ?> access)
                || !(access.get("roles") instanceof Collection<?> names)) {
            return List.of();
        }
        return Arrays.stream(Role.values())
                .filter(role -> names.contains(role.name()))
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
                .toList();
    }
}
