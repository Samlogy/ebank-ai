package com.novabank;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

public final class TestUsers {

    private TestUsers() {
    }

    /** Session web d'Alice Martin, ou de Bob Durand si le sujet commence par {@code bob}. */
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
                        .claim("email", "alice@example.test").claim("given_name", subject.startsWith("bob") ? "Bob" : "Alice")
                        .claim("family_name", subject.startsWith("bob") ? "Durand" : "Martin")
                        .claim("acr", acr))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
}
