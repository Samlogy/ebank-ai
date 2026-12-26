package com.novabank.shared.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

class StepUpLoginTest {

    private final StepUpLogin login = new StepUpLogin(new InMemoryClientRegistrationRepository(
            ClientRegistration.withRegistrationId("keycloak").clientId("ebank-bff")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .authorizationUri("https://idp.test/auth").tokenUri("https://idp.test/token").build()),
            "http://localhost:4200");
    private final MockHttpSession session = new MockHttpSession();

    @Test
    void shouldReturnToTheRequestedPageOnlyOnce() throws Exception {
        start("/transfers/3f1c");
        assertThat(finish()).isEqualTo("http://localhost:4200/transfers/3f1c");
        assertThat(finish()).isEqualTo("http://localhost:4200/dashboard");
    }

    @Test
    void shouldForgetAnAbandonedStepUp() throws Exception {
        start("/transfers/3f1c");
        start(null);
        assertThat(finish()).isEqualTo("http://localhost:4200/dashboard");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.test", "//evil.test", "/\\evil.test", "@evil.test", ".evil.test",
            "/a?x=1", "/a//evil.test", "/a\r\nSet-Cookie:x", ""})
    void shouldNeverLeaveTheApplication(String returnTo) throws Exception {
        start(returnTo);
        assertThat(finish()).isEqualTo("http://localhost:4200/dashboard");
    }

    private void start(String returnTo) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/authorization/keycloak");
        request.setSession(session);
        if (returnTo != null) {
            request.setParameter("step_up", "true");
            request.setParameter("return_to", returnTo);
        }
        assertThat(login.resolve(request)).isNotNull();
    }

    private String finish() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        login.onAuthenticationSuccess(request, response, null);
        return response.getRedirectedUrl();
    }
}
