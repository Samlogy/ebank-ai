package com.novabank.accounts;

import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.accounts.application.AccountService;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerQueries;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Contexte et appels communs aux tests du module. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class AccountsApiTest {

    static final String ACCOUNTS = "/api/v1/accounts";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AccountService accounts;

    /** Le bouchon renvoie 0 ; l'espion permet de compter les appels et de simuler des soldes. */
    @MockitoSpyBean
    LedgerQueries ledger;

    /** Même objet que {@link #ledger}, vu par son autre interface. */
    @Autowired
    LedgerCommands ledgerCommands;

    /** Premier appel : crée le client, puis son compte courant en asynchrone. */
    String checkingAccount(String subject) throws Exception {
        String body = await().atMost(Duration.ofSeconds(5)).until(
                () -> list(subject).andReturn().getResponse().getContentAsString(),
                json -> JsonPath.<Integer>read(json, "$.length()") > 0);
        return JsonPath.read(body, "$[0].id");
    }

    ResultActions list(String subject) throws Exception {
        return mvc.perform(get(ACCOUNTS).with(TestUsers.customer(subject))).andExpect(status().isOk());
    }

    ResultActions openSavings(String subject) throws Exception {
        return mvc.perform(post(ACCOUNTS).with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SAVINGS\"}"));
    }

    ResultActions rename(String subject, String path, String body) throws Exception {
        return mvc.perform(patch(path).with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    UUID customerId(String subject) {
        return jdbc.sql("select id from customers.customer where keycloak_id = ?").param(subject)
                .query(UUID.class).single();
    }

    String iban(String accountId) {
        return jdbc.sql("select iban from accounts.account where id = ?").param(UUID.fromString(accountId))
                .query(String.class).single();
    }

    List<String> audited(String type, String subject) {
        UUID actor = customerId(subject);
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = ? and actor_id = ?")
                        .params(type, actor).query(String.class).list(),
                rows -> !rows.isEmpty());
    }
}
