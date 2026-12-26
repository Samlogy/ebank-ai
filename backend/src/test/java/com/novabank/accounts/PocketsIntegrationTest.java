package com.novabank.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.shared.api.Money;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class PocketsIntegrationTest extends AccountsApiTest {

    private final String alice = "sub-" + UUID.randomUUID();
    private final String bob = "sub-" + UUID.randomUUID();

    @Test
    void AC6_shouldCreatePocketWithGoal() throws Exception {
        String account = accountPath(alice);
        String body = create(alice, account, """
                {"name":" Vacances ","goalAmount":{"amount":"1500.5","currency":"EUR"}}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Vacances"))
                .andExpect(jsonPath("$.goalAmount.amount").value("1500.50"))
                .andExpect(jsonPath("$.balance.amount").value("0.00"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        String pocketId = JsonPath.read(body, "$.id");

        detail(alice, account).andExpect(jsonPath("$.pockets.length()").value(1))
                .andExpect(jsonPath("$.pockets[0].id").value(pocketId));
        verify(ledgerCommands).openLedgerAccount(LedgerOwnerType.POCKET, UUID.fromString(pocketId),
                Currency.getInstance("EUR"));
        assertThat(audited("PocketCreated", alice)).singleElement().asString().contains(pocketId)
                .doesNotContain("Vacances");
    }

    @Test
    void AC6_shouldRefuseNameAlreadyUsedInTheAccountOnly() throws Exception {
        String account = accountPath(alice);
        pocket(alice, account, "Impôts");
        create(alice, account, "{\"name\":\"Impôts\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POCKET_NAME_TAKEN"));
        create(bob, accountPath(bob), "{\"name\":\"Impôts\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.goalAmount").isEmpty());
    }

    @Test
    void AC6_shouldHoldTheLimitOfTenWithConcurrentRequests() throws Exception {
        String account = accountPath(alice);
        List<Integer> statuses = inParallel(13, i -> create(alice, account, "{\"name\":\"Pocket " + i + "\"}"));
        assertThat(statuses).containsOnly(201, 409);
        assertThat(statuses.stream().filter(code -> code == 201)).hasSize(10);
        String refused = "{\"name\":\"De trop\"}";
        create(alice, account, refused).andExpect(jsonPath("$.code").value("POCKET_LIMIT_REACHED"));

        String first = JsonPath.read(detail(alice, account).andReturn().getResponse().getContentAsString(),
                "$.pockets[0].id");
        close(alice, account + "/pockets/" + first).andExpect(status().isOk());
        create(alice, account, refused).andExpect(status().isCreated());
    }

    @Test
    void AC6_shouldKeepNamesUniqueWithConcurrentRenames() throws Exception {
        String account = accountPath(alice);
        List<String> created = List.of(pocket(alice, account, "A"), pocket(alice, account, "B"));
        assertThat(inParallel(2, i -> update(alice, created.get(i), "{\"name\":\"Commun\"}")))
                .containsExactlyInAnyOrder(200, 409);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"name\":\" \"}",
            "{\"name\":\"01234567890123456789012345678901234567890\"}",
            "{\"name\":\"A\",\"goalAmount\":{\"amount\":\"0.00\",\"currency\":\"EUR\"}}",
            "{\"name\":\"A\",\"goalAmount\":{\"amount\":\"-5\",\"currency\":\"EUR\"}}",
            "{\"name\":\"A\",\"goalAmount\":{\"amount\":\"1.005\",\"currency\":\"EUR\"}}",
            "{\"name\":\"A\",\"goalAmount\":{\"amount\":\"1e5\",\"currency\":\"EUR\"}}",
            "{\"name\":\"A\",\"goalAmount\":{\"amount\":\"5\",\"currency\":\"USD\"}}",
            "{\"name\":\"A\",\"goalAmount\":{\"currency\":\"EUR\"}}"})
    void AC6_shouldRefuseInvalidPocket(String body) throws Exception {
        create(alice, accountPath(alice), body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FROZEN", "CLOSED"})
    void AC6_shouldRequireAnActiveAccount(String accountStatus) throws Exception {
        String account = accountPath(alice);
        jdbc.sql("update accounts.account set status = ? where customer_id = ?")
                .params(accountStatus, customerId(alice)).update();
        create(alice, account, "{\"name\":\"Vacances\"}").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_ACTIVE"));
    }

    @Test
    void AC7_shouldNotClosePocketWithMoney() throws Exception {
        String account = accountPath(alice);
        String pocket = pocket(alice, account, "Vacances");
        doReturn(Money.of("0.01", "EUR")).when(ledger).balanceOf(ledgerAccountOf(pocket));

        close(alice, pocket).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POCKET_NOT_EMPTY"));
        detail(alice, account).andExpect(jsonPath("$.pockets[0].status").value("ACTIVE"));
    }

    @Test
    void AC8_shouldCloseEmptyPocketWithoutDeletingIt() throws Exception {
        String account = accountPath(alice);
        String pocket = pocket(alice, account, "Vacances");

        // Double clic : les deux réponses sont identiques.
        assertThat(inParallel(2, i -> close(alice, pocket))).containsExactly(200, 200);
        close(alice, pocket).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));

        detail(alice, account).andExpect(jsonPath("$.pockets").isEmpty());
        assertThat(jdbc.sql("select status from accounts.pocket where id = ?").param(idOf(pocket))
                .query(String.class).single()).isEqualTo("CLOSED");
        audited("PocketClosed", alice);
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3))
                .until(() -> audited("PocketClosed", alice).size() == 1);
        update(alice, pocket, "{\"name\":\"Autre\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POCKET_CLOSED"));
        // Le nom redevient libre.
        create(alice, account, "{\"name\":\"Vacances\"}").andExpect(status().isCreated());
    }

    @Test
    void shouldUpdateNameAndGoalSeparately() throws Exception {
        String account = accountPath(alice);
        pocket(alice, account, "Impôts");
        String pocket = pocket(alice, account, "Vacances");

        update(alice, pocket, "{\"goalAmount\":{\"amount\":\"800\",\"currency\":\"EUR\"}}").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Vacances"))
                .andExpect(jsonPath("$.goalAmount.amount").value("800.00"));
        update(alice, pocket, "{\"name\":\"Japon\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Japon"))
                .andExpect(jsonPath("$.goalAmount.amount").value("800.00"));
        update(alice, pocket, "{\"name\":\"Japon\"}").andExpect(status().isOk());
        update(alice, pocket, "{\"name\":\"Impôts\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("POCKET_NAME_TAKEN"));
        // Espace simple, puis espace cadratin.
        for (String blank : List.of(" ", "\\u2003")) {
            update(alice, pocket, "{\"name\":\"" + blank + "\"}").andExpect(status().isBadRequest());
        }
        for (String amount : List.of("-5", "1.005", "abc")) {
            update(alice, pocket, "{\"goalAmount\":{\"amount\":\"" + amount + "\",\"currency\":\"EUR\"}}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        update(alice, pocket, "{\"balance\":\"9\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FIELD_NOT_EDITABLE"));
    }

    @Test
    void AC4_shouldHidePocketsOfAnotherCustomer() throws Exception {
        String account = accountPath(alice);
        String pocket = pocket(alice, account, "Vacances");
        String bobAccount = accountPath(bob);

        create(bob, account, "{\"name\":\"X\"}").andExpect(status().isNotFound());
        update(bob, pocket, "{\"name\":\"X\"}").andExpect(status().isNotFound());
        close(bob, pocket).andExpect(status().isNotFound());
        // La pocket d'Alice, demandée à travers le compte de Bob.
        close(bob, bobAccount + "/pockets/" + idOf(pocket)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POCKET_NOT_FOUND"));
        detail(alice, account).andExpect(jsonPath("$.pockets[0].name").value("Vacances"));
    }

    @Test
    void AC3_shouldAddPocketsToTotalBalanceInOneLedgerCall() throws Exception {
        String account = accountPath(alice);
        openSavings(alice).andExpect(status().isCreated());
        UUID first = ledgerAccountOf(pocket(alice, account, "Vacances"));
        UUID second = ledgerAccountOf(pocket(alice, account, "Impôts"));
        close(alice, pocket(alice, account, "Fermée")).andExpect(status().isOk());
        doAnswer(call -> call.<Set<UUID>>getArgument(0).stream().collect(Collectors.toMap(Function.identity(),
                id -> Money.of(id.equals(first) ? "20.10" : id.equals(second) ? "0.20" : "100", "EUR"))))
                .when(ledger).balancesOf(anySet());

        for (ResultActions response : List.of(list(alice), detail(alice, account))) {
            String body = response.andReturn().getResponse().getContentAsString();
            String prefix = body.startsWith("[") ? "$[0]" : "$";
            assertThat(JsonPath.<String>read(body, prefix + ".mainBalance.amount")).isEqualTo("100.00");
            assertThat(JsonPath.<String>read(body, prefix + ".totalBalance.amount")).isEqualTo("120.30");
            assertThat(JsonPath.<List<String>>read(body, prefix + ".pockets[*].balance.amount"))
                    .containsExactly("20.10", "0.20");
        }

        clearInvocations(ledger);
        list(alice).andExpect(jsonPath("$[1].totalBalance.amount").value("100.00"))
                .andExpect(jsonPath("$[1].pockets").isEmpty());
        verify(ledger, times(1)).balancesOf(anySet());
        verify(ledger, never()).balanceOf(any());
    }

    @Test
    void shouldPublishTheContractOfTheSpec() throws Exception {
        String pockets = ACCOUNTS + "/{accountId}/pockets";
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['" + pockets + "'].post").exists())
                .andExpect(jsonPath("$.paths['" + pockets + "/{pocketId}'].patch").exists())
                .andExpect(jsonPath("$.paths['" + pockets + "/{pocketId}/close'].post").exists())
                .andExpect(jsonPath("$.components.schemas.Pocket.properties.keys()",
                        containsInAnyOrder("id", "name", "balance", "goalAmount", "status")));
    }

    private interface Call {
        ResultActions perform(int index) throws Exception;
    }

    private static List<Integer> inParallel(int count, Call call) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            List<Future<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                calls.add(executor.submit(() -> {
                    start.await();
                    return call.perform(index).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> pending : calls) {
                statuses.add(pending.get());
            }
        }
        return statuses;
    }

    private String accountPath(String subject) throws Exception {
        return ACCOUNTS + "/" + checkingAccount(subject);
    }

    /** Crée une pocket et renvoie son chemin. */
    private String pocket(String subject, String account, String name) throws Exception {
        String body = create(subject, account, "{\"name\":\"" + name + "\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return account + "/pockets/" + JsonPath.<String>read(body, "$.id");
    }

    private static UUID idOf(String path) {
        return UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
    }

    private UUID ledgerAccountOf(String pocket) {
        return jdbc.sql("select ledger_account_id from accounts.pocket where id = ?").param(idOf(pocket))
                .query(UUID.class).single();
    }

    private ResultActions detail(String subject, String account) throws Exception {
        return mvc.perform(get(account).with(TestUsers.customer(subject))).andExpect(status().isOk());
    }

    private ResultActions create(String subject, String account, String body) throws Exception {
        return mvc.perform(post(account + "/pockets").with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(String subject, String pocket, String body) throws Exception {
        return mvc.perform(patch(pocket).with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions close(String subject, String pocket) throws Exception {
        return mvc.perform(post(pocket + "/close").with(TestUsers.customer(subject)).with(csrf()));
    }
}
