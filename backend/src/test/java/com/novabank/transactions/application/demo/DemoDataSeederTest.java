package com.novabank.transactions.application.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.accounts.api.AccountOpening;
import com.novabank.customers.api.CustomerRegistration;
import com.novabank.ledger.api.LedgerCommands;
import jakarta.persistence.EntityManager;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Démarrage réel avec le profil {@code dev} sur une base vide. */
@SpringBootTest(properties = {"novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank",
        "ebank.seed.until=2026-12-20T12:00:00Z"})
@ActiveProfiles("dev")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoDataSeederTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    MockMvc mvc;

    @Autowired
    DemoDataSeeder seeder;

    @Test
    void AC7_shouldShowAYearOfHistoryToAliceAndBob() throws Exception {
        long customerPostings = count("""
                ledger.posting p join ledger.ledger_account a on a.id = p.ledger_account_id
                where a.owner_type <> 'BANK_INTERNAL'""");
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(count("transactions.transaction_view")).isEqualTo(customerPostings));

        for (DemoPerson person : DemoPerson.ALL) {
            mvc.perform(get("/api/v1/transactions?from=2025-12-20&to=2026-12-20&q=SALAIRE&limit=100")
                            .with(TestUsers.customer(person.subject())))
                    .andExpect(jsonPath("$.items.length()").value(12))
                    .andExpect(jsonPath("$.items[0].bookedAt").value("2026-11-28T05:00:00Z"))
                    .andExpect(jsonPath("$.items[0].counterpartyName").value(person.employer()));
            mvc.perform(get("/api/v1/transactions?q=Carrefour").with(TestUsers.customer(person.subject())))
                    .andExpect(jsonPath("$.items[0].merchant").value("Carrefour City"))
                    .andExpect(jsonPath("$.items[0].label").value("CB CARREFOUR CITY 1234 PARIS 15"));
        }
        // La première connexion retrouve le client créé au démarrage, et son compte n'est pas ouvert deux fois.
        assertThat(count("customers.customer")).isEqualTo(2);
        assertThat(count("accounts.account")).isEqualTo(2);
        assertThat(count("accounts.pocket")).isEqualTo(3);
    }

    @Test
    void AC7_shouldOnlyWriteThroughTheLedger() {
        long entries = count("ledger.journal_entry");
        assertThat(entries).isEqualTo(DemoHistory.until(Instant.parse("2026-12-20T12:00:00Z")).size());
        assertThat(count("ledger.journal_entry where reference_type <> 'DEMO'")).isZero();
        // Antidatées dans le ledger, mais l'audit garde le moment réel.
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(count("audit.audit_event "
                + "where type = 'LedgerEntryPosted' and occurred_at < now() - interval '5 days' "
                + "and (payload->>'recordedAt')::timestamptz > now() - interval '1 hour'")).isPositive());
        // Chaque écriture passée par LedgerCommands est auditée, et les soldes suivent.
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() ->
                assertThat(count("audit.audit_event where type = 'LedgerEntryPosted'")).isEqualTo(entries));
        assertThat(count("""
                ledger.ledger_balance b where balance <>
                (select sum(amount) from ledger.posting p where p.ledger_account_id = b.ledger_account_id)""")).isZero();
    }

    @Test
    void AC7_shouldLeaveANonEmptyDatabaseAlone() {
        long entries = count("ledger.journal_entry");
        seeder.run(null);
        assertThat(count("ledger.journal_entry")).isEqualTo(entries);
        assertThat(count("customers.customer")).isEqualTo(2);
    }

    /** Sinon alice et bob ne retrouveraient pas leur historique en se connectant. */
    @Test
    void AC7_shouldUseTheIdentifiersOfTheKeycloakRealm() throws IOException {
        Object realm = JsonPath.parse(new File("../infra/keycloak/ebank-realm.json")).json();
        for (DemoPerson person : DemoPerson.ALL) {
            List<List<String>> users = List.of(
                    JsonPath.read(realm, "$.users[?(@.username == '%s')].id".formatted(person.username())),
                    JsonPath.read(realm, "$.users[?(@.username == '%s')].email".formatted(person.username())),
                    JsonPath.read(realm, "$.users[?(@.username == '%s')].firstName".formatted(person.username())),
                    JsonPath.read(realm, "$.users[?(@.username == '%s')].lastName".formatted(person.username())));
            assertThat(users).containsExactly(List.of(person.subject()), List.of(person.email()),
                    List.of(person.firstName()), List.of(person.lastName()));
        }
    }

    /** Le générateur crée de l'argent. */
    @ParameterizedTest
    @CsvSource({"dev, true, 1", "dev, false, 0", "prod, true, 0", "default, true, 0"})
    void shouldNeverRunOutsideTheDevProfile(String profile, String enabled, int expected) {
        new ApplicationContextRunner()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles(profile))
                .withPropertyValues("ebank.seed.enabled=" + enabled)
                .withBean(SeedProperties.class, () -> new SeedProperties(true, null))
                .withBean(CustomerRegistration.class, () -> mock(CustomerRegistration.class))
                .withBean(AccountOpening.class, () -> mock(AccountOpening.class))
                .withBean(LedgerCommands.class, () -> mock(LedgerCommands.class))
                .withBean(EntityManager.class, () -> mock(EntityManager.class))
                .withUserConfiguration(DemoDataSeeder.class)
                .run(context -> assertThat(context.getBeansOfType(DemoDataSeeder.class)).hasSize(expected));
    }

    private long count(String from) {
        return jdbc.sql("select count(*) from " + from).query(Long.class).single();
    }
}
