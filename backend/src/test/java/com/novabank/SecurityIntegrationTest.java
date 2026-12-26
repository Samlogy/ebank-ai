package com.novabank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

// Vrai serveur embarqué : sinon Boot ignore server.servlet.session.cookie.* et le cookie testé est factice.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SecurityIntegrationTest.KeycloakStub.class})
class SecurityIntegrationTest {

    private static final SimpleGrantedAuthority CUSTOMER = new SimpleGrantedAuthority("ROLE_CUSTOMER");

    private static final TestIssuer ISSUER = TestIssuer.INSTANCE;

    @DynamicPropertySource
    static void issuer(DynamicPropertyRegistry registry) {
        registry.add("novabank.keycloak.issuer-uri", ISSUER::uri);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    SessionRepository<?> sessions;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ClientRegistrationRepository registrations;

    @Test
    void AC1_shouldReportHealthUpWithDatabaseAndRedis() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.redis.status").value("UP"));
    }

    @Test
    void AC2_shouldReturn401WithoutRedirectWhenAnonymous() throws Exception {
        mvc.perform(get("/api/v1/me").accept(MediaType.TEXT_HTML, MediaType.ALL))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void AC3_shouldReturnIdentityForWebSession() throws Exception {
        mvc.perform(get("/api/v1/me").with(oidcLogin()
                        .idToken(token -> token.subject("alice-id")
                                .claim("preferred_username", "alice").claim("email", "alice@example.test"))
                        .authorities(CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("alice-id"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.email").value("alice@example.test"))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void AC3_shouldOnlySendHardenedSessionCookieAndUsePkce() throws Exception {
        mvc.perform(get("/oauth2/authorization/keycloak"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith("https://idp.test/auth?")))
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("code_challenge_method=S256")))
                .andExpect(cookie().httpOnly("SESSION", true))
                .andExpect(cookie().sameSite("SESSION", "Lax"));
    }

    /** SPEC-004 AC-10. */
    @Test
    void shouldAskKeycloakForAnOtpOnlyOnStepUp() throws Exception {
        mvc.perform(get("/oauth2/authorization/keycloak?step_up=true&return_to=/transfers/42"))
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("acr_values=otp")))
                .andExpect(header().string(HttpHeaders.LOCATION, containsString("code_challenge_method=S256")));
        mvc.perform(get("/oauth2/authorization/keycloak"))
                .andExpect(header().string(HttpHeaders.LOCATION, not(containsString("acr_values"))));
    }

    @Test
    void AC4_shouldInvalidateSessionAndPointToKeycloakLogout() throws Exception {
        String sessionId = createSession(sessions);
        mvc.perform(post("/logout").cookie(sessionCookie(sessionId)).with(csrf())
                        .with(oidcLogin().clientRegistration(registrations.findByRegistrationId("keycloak"))))
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith("https://idp.test/logout?id_token_hint=")))
                .andExpect(header().string(HttpHeaders.LOCATION,
                        containsString("post_logout_redirect_uri=http://localhost:4200/")));
        assertThat(sessions.findById(sessionId)).isNull();
    }

    @Test
    void AC4_shouldKeepSessionWhenLogoutHasNoCsrfToken() throws Exception {
        String sessionId = createSession(sessions);
        mvc.perform(post("/logout").cookie(sessionCookie(sessionId)).with(oidcLogin()))
                .andExpect(status().isForbidden());
        assertThat(sessions.findById(sessionId)).isNotNull();
    }

    @Test
    void AC5_shouldRejectPostWithoutCsrfToken() throws Exception {
        mvc.perform(post("/api/v1/me").with(oidcLogin().authorities(CUSTOMER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void AC5_shouldLetPostWithCsrfTokenThrough() throws Exception {
        mvc.perform(post("/api/v1/me").with(csrf()).with(oidcLogin().authorities(CUSTOMER)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void shouldReserveAdminApiToAdministratorsWithABearerJwtToo() throws Exception {
        mvc.perform(post("/api/v1/admin/transactions/rebuild").header(HttpHeaders.AUTHORIZATION, "Bearer "
                + ISSUER.token(ISSUER.uri(), "ebank-api", Instant.now().plusSeconds(300))))
                .andExpect(status().isForbidden());
    }

    @Test
    void AC6_shouldAcceptBearerJwt() throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer "
                        + ISSUER.token(ISSUER.uri(), "ebank-api", Instant.now().plusSeconds(300))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(cookie().doesNotExist("SESSION"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejectedTokens")
    void AC6_shouldRejectInvalidBearerJwt(String reason, String token) throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("invalid_token")))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    static Stream<Arguments> rejectedTokens() {
        Instant later = Instant.now().plusSeconds(300);
        return Stream.of(
                Arguments.of("illisible", "forged"),
                Arguments.of("signature", ISSUER.forgedToken()),
                Arguments.of("audience", ISSUER.token(ISSUER.uri(), "account", later)),
                Arguments.of("issuer", ISSUER.token("https://evil.test", "ebank-api", later)),
                Arguments.of("expiré", ISSUER.token(ISSUER.uri(), "ebank-api", Instant.now().minusSeconds(600))));
    }

    @Test
    void AC9_shouldServeOpenApiDocumentation() throws Exception {
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/me'].get.responses['401']").exists());
    }

    @Test
    void shouldNotExposePrometheusAnonymously() throws Exception {
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldCreateOneSchemaPerModule() {
        assertThat(jdbc.sql("select schema_name from information_schema.schemata").query(String.class).list())
                .contains("customers", "accounts", "ledger", "payments", "transactions", "cards", "conversations",
                        "ai", "notifications", "documents", "analytics", "audit");
    }

    private static <S extends Session> String createSession(SessionRepository<S> repository) {
        S session = repository.createSession();
        repository.save(session);
        return session.getId();
    }

    private static Cookie sessionCookie(String sessionId) {
        return new Cookie("SESSION", Base64.getEncoder().encodeToString(sessionId.getBytes(StandardCharsets.UTF_8)));
    }

    /** Évite de dépendre d'un Keycloak démarré : seules les métadonnées du fournisseur sont simulées. */
    @TestConfiguration(proxyBeanMethods = false)
    static class KeycloakStub {

        @Bean
        @Primary
        ClientRegistrationRepository stubRegistrations() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("keycloak")
                    .clientId("ebank-bff").clientSecret("test")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                    .scope("openid")
                    .authorizationUri("https://idp.test/auth").tokenUri("https://idp.test/token")
                    .jwkSetUri("https://idp.test/jwks")
                    .providerConfigurationMetadata(Map.of("end_session_endpoint", "https://idp.test/logout"))
                    .build());
        }
    }
}
