package com.novabank.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.Jwt;

class StrongAuthenticationTest {

    private final StrongAuthentication authentication = new StrongAuthentication();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldReadTheLevelOfAWebSession() {
        assertThat(isStrong(webUser("otp"))).isTrue();
        assertThat(isStrong(webUser("password"))).isFalse();
    }

    @Test
    void shouldReadTheLevelOfAMobileToken() {
        assertThat(isStrong(jwt(Map.of("sub", "alice", "acr", "otp")))).isTrue();
        assertThat(isStrong(jwt(Map.of("sub", "alice", "acr", "password")))).isFalse();
        assertThat(isStrong(jwt(Map.of("sub", "alice")))).isFalse();
    }

    @Test
    void shouldBeWeakWithoutAToken() {
        assertThat(authentication.isPresent()).isFalse();
        assertThat(isStrong("alice")).isFalse();
    }

    private boolean isStrong(Object principal) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(principal, null));
        return authentication.isPresent();
    }

    private static DefaultOidcUser webUser(String acr) {
        return new DefaultOidcUser(List.of(), new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", "alice", "acr", acr)));
    }

    private static Jwt jwt(Map<String, Object> claims) {
        return new Jwt("token", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "none"), claims);
    }
}
