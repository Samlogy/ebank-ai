package com.novabank;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** Contexte réel, sans bean de sécurité simulé : détecte les cycles que KeycloakStub masquerait. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@Import(TestcontainersConfiguration.class)
class ApplicationStartupTest {

    @Autowired
    ClientRegistrationRepository registrations;

    @Test
    void AC1_shouldStartEvenWhenKeycloakIsUnreachable() {
        assertThat(registrations).isNotNull();
    }
}
