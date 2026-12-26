package com.novabank.transactions.application.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.novabank.TestcontainersConfiguration;
import com.novabank.accounts.api.AccountOpening;
import com.novabank.customers.api.CustomerRegistration;
import com.novabank.ledger.api.LedgerCommands;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Une création interrompue ne laisse rien : sinon la base ne serait plus vide, et le générateur ne se relancerait pas. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@Import(TestcontainersConfiguration.class)
class DemoDataRollbackTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AutowireCapableBeanFactory beans;

    @Autowired
    CustomerRegistration customers;

    @Autowired
    AccountOpening accounts;

    @Autowired
    LedgerCommands ledger;

    @Autowired
    EntityManager entities;

    @Test
    void AC7_shouldLeaveNothingAfterAFailure() {
        AtomicInteger posted = new AtomicInteger();
        LedgerCommands failing = mock(LedgerCommands.class, delegatesTo(ledger));
        doAnswer(call -> {
            if (posted.incrementAndGet() > 120) {
                throw new IllegalStateException("panne");
            }
            return ledger.post(call.getArgument(0));
        }).when(failing).post(any());
        // Absent de ce profil : créé à la main, puis décoré par Spring comme le vrai, transaction comprise.
        DemoDataSeeder seeder = (DemoDataSeeder) beans.applyBeanPostProcessorsAfterInitialization(new DemoDataSeeder(
                new SeedProperties(true, null), customers, accounts, failing, entities), "demoDataSeeder");

        assertThat(customers.hasCustomers()).isFalse();
        // La base est partagée avec les tests du ledger, qui y ouvrent des comptes.
        long ledgerAccounts = count("ledger.ledger_account");
        assertThatIllegalStateException().isThrownBy(() -> seeder.run(null)).withMessage("panne");

        assertThat(posted).hasValue(121);
        assertThat(customers.hasCustomers()).isFalse();
        assertThat(count("accounts.account")).isZero();
        assertThat(count("ledger.ledger_account")).isEqualTo(ledgerAccounts);
        assertThat(count("ledger.journal_entry where reference_type = 'DEMO'")).isZero();
        assertThat(count("shared.event_publication where serialized_event like '%DEMO%'")).isZero();
    }

    private long count(String from) {
        return jdbc.sql("select count(*) from " + from).query(Long.class).single();
    }

    @Test
    void shouldNameThePropertyWhenTheEndIsInTheFuture() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new SeedProperties(true, Instant.now().plusSeconds(3600)))
                .withMessageContaining("ebank.seed.until");
    }
}
