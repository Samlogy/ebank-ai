package com.novabank.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.accounts.application.AccountService;
import com.novabank.accounts.domain.Iban;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.shared.api.Money;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import(TestcontainersConfiguration.class)
class AccountsIntegrationTest {

    private static final String ACCOUNTS = "/api/v1/accounts";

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

    private final String alice = "sub-" + UUID.randomUUID();
    private final String bob = "sub-" + UUID.randomUUID();

    @Test
    void AC1_shouldOpenCheckingAccountWhenCustomerRegisters(CapturedOutput output) throws Exception {
        String accountId = checkingAccount(alice);

        Map<String, Object> row = jdbc.sql("select * from accounts.account where id = ?")
                .param(UUID.fromString(accountId)).query().singleRow();
        assertThat(row).containsEntry("type", "CHECKING").containsEntry("currency", "EUR")
                .containsEntry("status", "ACTIVE").containsEntry("bic", "NOVAFRPPXXX")
                .containsEntry("customer_id", customerId(alice));
        assertThat(row.get("ledger_account_id")).isNotNull();
        String iban = (String) row.get("iban");
        assertThat(new Iban(iban).value()).isEqualTo(iban);
        assertThat(audited("AccountOpened", alice)).singleElement().asString().contains(accountId)
                .doesNotContain(iban);
        assertThat(output).contains(accountId).doesNotContain(iban, new Iban(iban).masked());
        verify(ledgerCommands).openLedgerAccount(LedgerOwnerType.CUSTOMER_ACCOUNT, UUID.fromString(accountId),
                Currency.getInstance("EUR"));
    }

    @Test
    void AC1_shouldNotOpenSecondCheckingAccountWhenEventIsReplayed() throws Exception {
        checkingAccount(alice);
        accounts.openCheckingAccount(customerId(alice));
        list(alice).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void AC2_shouldOpenUpToThreeSavingsAccounts() throws Exception {
        checkingAccount(alice);
        openSavings(alice).andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, containsString(ACCOUNTS + "/")))
                .andExpect(jsonPath("$.type").value("SAVINGS"))
                .andExpect(jsonPath("$.label").value("Compte épargne"));
        openSavings(alice).andExpect(status().isCreated());
        openSavings(alice).andExpect(status().isCreated());
        openSavings(alice).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LIMIT_REACHED"));
        list(alice).andExpect(jsonPath("$[*].type",
                containsInAnyOrder("CHECKING", "SAVINGS", "SAVINGS", "SAVINGS")));
    }

    @Test
    void AC2_shouldHoldTheLimitWithConcurrentRequests() throws Exception {
        checkingAccount(alice);
        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            List<Future<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                calls.add(executor.submit(() -> {
                    start.await();
                    return openSavings(alice).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> call : calls) {
                statuses.add(call.get());
            }
        }
        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses.stream().filter(code -> code == 201)).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"type\":\"CHECKING\"}", "{}", "{\"type\":\"JOINT\"}"})
    void AC2_shouldOnlyLetCustomerOpenSavings(String body) throws Exception {
        checkingAccount(alice);
        mvc.perform(post(ACCOUNTS).with(TestUsers.customer(alice)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        list(alice).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void AC3_shouldListOnlyOwnAccountsWithBalancesInOneLedgerCall() throws Exception {
        String accountId = checkingAccount(alice);
        String bobAccountId = checkingAccount(bob);
        openSavings(alice).andExpect(status().isCreated());
        clearInvocations(ledger);
        UUID checkingLedgerId = jdbc.sql("select ledger_account_id from accounts.account where id = ?")
                .param(UUID.fromString(accountId)).query(UUID.class).single();
        doAnswer(call -> call.<Set<UUID>>getArgument(0).stream().collect(Collectors.toMap(Function.identity(),
                id -> Money.of(id.equals(checkingLedgerId) ? "1250.5" : "30", "EUR"))))
                .when(ledger).balancesOf(anySet());

        list(alice).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(accountId))
                .andExpect(jsonPath("$[0].mainBalance.amount").value("1250.50"))
                .andExpect(jsonPath("$[0].mainBalance.currency").value("EUR"))
                .andExpect(jsonPath("$[0].totalBalance.amount").value("1250.50"))
                .andExpect(jsonPath("$[1].type").value("SAVINGS"))
                .andExpect(jsonPath("$[1].mainBalance.amount").value("30.00"))
                .andExpect(jsonPath("$[?(@.id == '" + bobAccountId + "')]").isEmpty());

        verify(ledger, times(1)).balancesOf(anySet());
        verify(ledger, never()).balanceOf(any());
    }

    @Test
    void AC4_shouldHideAccountsOfAnotherCustomer() throws Exception {
        String bobAccount = ACCOUNTS + "/" + checkingAccount(bob);
        checkingAccount(alice);

        for (String path : List.of(bobAccount, bobAccount + "/rib", ACCOUNTS + "/" + UUID.randomUUID())) {
            mvc.perform(get(path).with(TestUsers.customer(alice))).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        }
        rename(alice, bobAccount, "{\"label\":\"Volé\"}").andExpect(status().isNotFound());
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).until(() -> jdbc.sql(
                        "select count(*) from audit.audit_event where type = 'RibViewed' and actor_id in (?, ?)")
                .params(customerId(alice), customerId(bob)).query(Integer.class).single() == 0);
    }

    @Test
    void AC5_shouldMaskIbanInDetail() throws Exception {
        String accountId = checkingAccount(alice);
        String body = mvc.perform(get(ACCOUNTS + "/" + accountId).with(TestUsers.customer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bic").value("NOVAFRPPXXX"))
                .andExpect(jsonPath("$.ibanMasked").value(containsString(" **** ")))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain(iban(accountId));
    }

    @Test
    void AC5_shouldReturnFullRibAndAuditIt() throws Exception {
        String accountId = checkingAccount(alice);
        mvc.perform(get(ACCOUNTS + "/" + accountId + "/rib").with(TestUsers.customer(alice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban(accountId)))
                .andExpect(jsonPath("$.holder").value("Alice Martin"))
                .andExpect(jsonPath("$.bic").value("NOVAFRPPXXX"))
                .andExpect(jsonPath("$.bankName").value("NovaBank"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        assertThat(audited("RibViewed", alice)).singleElement().asString().contains(accountId)
                .doesNotContain(iban(accountId));
    }

    @Test
    void AC9_shouldRenameAccount() throws Exception {
        String path = ACCOUNTS + "/" + checkingAccount(alice);
        rename(alice, path, "{\"label\":\" Quotidien \"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Quotidien"));
        mvc.perform(get(path).with(TestUsers.customer(alice))).andExpect(jsonPath("$.label").value("Quotidien"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"iban", "type", "currency", "status"})
    void AC9_shouldRefuseToChangeAnythingElse(String field) throws Exception {
        String path = ACCOUNTS + "/" + checkingAccount(alice);
        rename(alice, path, "{\"label\":\"Quotidien\",\"" + field + "\":\"X\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FIELD_NOT_EDITABLE"));
        mvc.perform(get(path).with(TestUsers.customer(alice))).andExpect(jsonPath("$.label").value("Compte courant"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"label\":\"  \"}", "{\"label\":\"a\\u0000b\"}",
            "{\"label\":\"0123456789012345678901234567890123456789012345678901234567890\"}"})
    void AC9_shouldRefuseInvalidLabel(String body) throws Exception {
        rename(alice, ACCOUNTS + "/" + checkingAccount(alice), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(endsWith("label")));
    }

    @Test
    void shouldPublishTheContractOfTheSpec() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['" + ACCOUNTS + "'].keys()", containsInAnyOrder("get", "post")))
                .andExpect(jsonPath("$.paths['" + ACCOUNTS + "/{accountId}'].keys()",
                        containsInAnyOrder("get", "patch")))
                .andExpect(jsonPath("$.paths['" + ACCOUNTS + "/{accountId}/rib'].get").exists())
                .andExpect(jsonPath("$.components.schemas.Money.properties.amount.type").value("string"))
                .andExpect(jsonPath("$.components.schemas.Rib").exists())
                .andExpect(jsonPath("$.components.schemas.Account").exists());
    }

    /** Premier appel : crée le client, puis son compte courant en asynchrone. */
    private String checkingAccount(String subject) throws Exception {
        String body = await().atMost(Duration.ofSeconds(5)).until(
                () -> list(subject).andReturn().getResponse().getContentAsString(),
                json -> JsonPath.<Integer>read(json, "$.length()") > 0);
        return JsonPath.read(body, "$[0].id");
    }

    private ResultActions list(String subject) throws Exception {
        return mvc.perform(get(ACCOUNTS).with(TestUsers.customer(subject))).andExpect(status().isOk());
    }

    private ResultActions openSavings(String subject) throws Exception {
        return mvc.perform(post(ACCOUNTS).with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SAVINGS\"}"));
    }

    private ResultActions rename(String subject, String path, String body) throws Exception {
        return mvc.perform(patch(path).with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID customerId(String subject) {
        return jdbc.sql("select id from customers.customer where keycloak_id = ?").param(subject)
                .query(UUID.class).single();
    }

    private String iban(String accountId) {
        return jdbc.sql("select iban from accounts.account where id = ?").param(UUID.fromString(accountId))
                .query(String.class).single();
    }

    private List<String> audited(String type, String subject) {
        UUID actor = customerId(subject);
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = ? and actor_id = ?")
                        .params(type, actor).query(String.class).list(),
                rows -> !rows.isEmpty());
    }
}
