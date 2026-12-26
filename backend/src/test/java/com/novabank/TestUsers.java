package com.novabank;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class TestUsers {

    private TestUsers() {
    }

    /** Session web d'Alice Martin, avec un sujet Keycloak propre à chaque test. */
    public static RequestPostProcessor customer(String subject) {
        return session(subject, "password");
    }

    /** Même session, après la saisie d'un code OTP. */
    public static RequestPostProcessor strongCustomer(String subject) {
        return session(subject, "otp");
    }

    /** Employé sans profil client. */
    public static RequestPostProcessor admin(String subject) {
        return oidcLogin().idToken(token -> token.subject(subject).claim("preferred_username", "admin"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static RequestPostProcessor session(String subject, String acr) {
        return oidcLogin().idToken(token -> token.subject(subject).claim("preferred_username", "alice")
                        .claim("email", "alice@example.test").claim("given_name", "Alice").claim("family_name", "Martin")
                        .claim("acr", acr))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
}
