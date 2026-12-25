package com.novabank.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.novabank.TestcontainersConfiguration;
import com.novabank.customers.api.events.CustomerProfileUpdated;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@Import(TestcontainersConfiguration.class)
class AuditTrailIntegrationTest {

    @Autowired
    ApplicationEventPublisher publisher;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    IncompleteEventPublications incomplete;

    @Test
    void shouldPersistEventAndEmptyThePublicationRegistry() {
        Map<String, Object> row = audit(UUID.randomUUID());

        assertThat(row).containsEntry("type", "CustomerProfileUpdated").containsEntry("actor_type", "HUMAN");
        assertThat(row.get("payload").toString()).contains("changedFields", "phone");
        awaitEmptyRegistry();
    }

    /** SPEC-002 §8 : un événement dont le traitement échoue reste dans le registre, puis est rejoué. */
    @Test
    void shouldKeepFailedEventInRegistryAndReplayIt() {
        UUID customerId = UUID.randomUUID();
        jdbc.sql("alter table audit.audit_event rename to audit_event_unavailable").update();
        try {
            publish(customerId);
            await().atMost(Duration.ofSeconds(5)).until(() -> jdbc.sql(
                            "select count(*) from shared.event_publication where status = 'FAILED'")
                    .query(Integer.class).single() == 1);
        } finally {
            jdbc.sql("alter table audit.audit_event_unavailable rename to audit_event").update();
        }

        incomplete.resubmitIncompletePublications(publication -> true);

        assertThat(awaitAudit(customerId)).containsEntry("type", "CustomerProfileUpdated");
        awaitEmptyRegistry();
    }

    @ParameterizedTest
    @ValueSource(strings = {"update audit.audit_event set type = 'x'", "delete from audit.audit_event",
            "truncate audit.audit_event"})
    void shouldRefuseToAlterTheAuditTrail(String sql) {
        audit(UUID.randomUUID());
        assertThatThrownBy(() -> jdbc.sql(sql).update()).hasMessageContaining("append-only");
    }

    private Map<String, Object> audit(UUID customerId) {
        publish(customerId);
        return awaitAudit(customerId);
    }

    private void publish(UUID customerId) {
        transactions.executeWithoutResult(status -> publisher.publishEvent(
                new CustomerProfileUpdated(customerId, List.of("phone"), Instant.now())));
    }

    private void awaitEmptyRegistry() {
        await().atMost(Duration.ofSeconds(5)).until(() -> jdbc.sql("select count(*) from shared.event_publication")
                .query(Integer.class).single() == 0);
    }

    private Map<String, Object> awaitAudit(UUID customerId) {
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select type, actor_type, payload::text as payload from audit.audit_event "
                        + "where actor_id = ?").param(customerId).query().listOfRows(),
                rows -> rows.size() == 1).getFirst();
    }
}
