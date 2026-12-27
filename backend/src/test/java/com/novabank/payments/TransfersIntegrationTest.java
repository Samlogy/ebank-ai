package com.novabank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.payments.application.TransferHousekeeping;
import com.novabank.shared.api.Money;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** SPEC-004, partie virements : de l'API jusqu'au ledger. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransfersIntegrationTest {

    private static final String TRANSFERS = "/api/v1/transfers";
    private static final Currency EUR = Currency.getInstance("EUR");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    LedgerCommands ledger;

    @Autowired
    LedgerQueries balances;

    @Autowired
    TransferHousekeeping housekeeping;

    private String alice;
    private String bob;
    private String source;
    private String target;

    @BeforeEach
    void openAccounts() throws Exception {
        alice = "alice-" + UUID.randomUUID();
        bob = "bob-" + UUID.randomUUID();
        source = checkingAccount(alice);
        target = checkingAccount(bob);
    }

    @Test
    void AC5_shouldExecuteTransferToAnotherCustomer() throws Exception {
        fund(source, "100");

        String id = idOf(transfer(alice, toIban(target, "30")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EXECUTED")).andExpect(jsonPath("$.amount.amount").value("30.00"))
                .andExpect(jsonPath("$.label").value("Loyer")).andExpect(jsonPath("$.executedAt").exists())
                .andExpect(jsonPath("$.targetName").value(masked(iban(target))))
                .andExpect(jsonPath("$.rejectionCode").isEmpty()));

        assertBalances("70.00", "30.00");
        Map<String, Object> entry = jdbc.sql("""
                select e.type, e.description, count(p.id) as postings from ledger.journal_entry e
                join ledger.posting p on p.journal_entry_id = e.id
                where e.reference_type = 'TRANSFER' and e.reference_id = ? group by e.id""")
                .param(UUID.fromString(id)).query().singleRow();
        assertThat(entry).containsEntry("type", "TRANSFER").containsEntry("description", "Loyer")
                .containsEntry("postings", 2L);
        assertThat(audited("TransferExecuted", id)).contains("30.00").doesNotContain("Loyer", iban(target));
        mvc.perform(get(TRANSFERS + "/" + id).with(TestUsers.customer(alice))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED"));
    }

    @Test
    void shouldHideTransfersFromOtherCustomersIncludingTheBeneficiary() throws Exception {
        fund(source, "1000");
        String executed = idOf(transfer(alice, toIban(target, "30")));
        String pending = pendingId(transfer(alice, toIban(target, "600")));
        mvc.perform(get(TRANSFERS + "/" + executed).with(TestUsers.customer(bob))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSFER_NOT_FOUND"));
        confirm(TestUsers.strongCustomer(bob), pending).andExpect(status().isNotFound());
        assertBalances("970.00", "30.00");
    }

    @Test
    void shouldNotUseTheAccountOrPocketOfAnotherCustomer() throws Exception {
        fund(target, "100");
        String pocket = pocket(bob, target);
        refused(alice, body(target, null, iban(source), "10"), 404, "ACCOUNT_NOT_FOUND");
        fund(source, "100");
        refused(alice, body(source, pocket, iban(target), "10"), 404, "POCKET_NOT_FOUND");
        refused(alice, toPocket(source, pocket, "10"), 404, "POCKET_NOT_FOUND");
        refused(alice, toOwnAccount(source, null, target, "10"), 404, "ACCOUNT_NOT_FOUND");
        assertBalances("100.00", "100.00");
    }

    @Test
    void AC6_shouldReplayTheSameResponseWithoutPayingTwice() throws Exception {
        fund(source, "100");
        String key = UUID.randomUUID().toString();
        String first = content(transfer(TestUsers.customer(alice), key, toIban(target, "30"))
                .andExpect(status().isCreated()));
        String second = content(transfer(TestUsers.customer(alice), key, toIban(target, "30.00"))
                .andExpect(status().isCreated()));
        assertThat(second).isEqualTo(first);
        assertBalances("70.00", "30.00");

        transfer(TestUsers.customer(alice), key, toIban(target, "31")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        // La clé est propre à chaque client.
        transfer(TestUsers.customer(bob), key, body(target, null, iban(source), "5")).andExpect(status().isCreated());
        assertBalances("75.00", "25.00");
    }

    @Test
    void AC6_shouldReplayRejectedAndPendingResponsesToo() throws Exception {
        String key = UUID.randomUUID().toString();
        String rejected = content(transfer(TestUsers.customer(alice), key, toIban(target, "30")));
        fund(source, "1000");
        assertThat(content(transfer(TestUsers.customer(alice), key, toIban(target, "30")))).isEqualTo(rejected);

        String pendingKey = UUID.randomUUID().toString();
        String pending = pendingId(transfer(TestUsers.customer(alice), pendingKey, toIban(target, "600")));
        assertThat(pendingId(transfer(TestUsers.customer(alice), pendingKey, toIban(target, "600"))))
                .isEqualTo(pending);
        assertBalances("1000.00", "0.00");
    }

    @Test
    void AC6_shouldPayOnceWithConcurrentDoubleClicks() throws Exception {
        fund(source, "100");
        String key = UUID.randomUUID().toString();
        List<String> responses = inParallel(8,
                i -> () -> content(transfer(TestUsers.customer(alice), key, toIban(target, "30"))));
        assertThat(responses).hasSize(8).containsOnly(responses.getFirst());
        assertBalances("70.00", "30.00");
    }

    @Test
    void AC6_shouldRequireAValidIdempotencyKey() throws Exception {
        fund(source, "100");
        mvc.perform(post(TRANSFERS).with(TestUsers.customer(alice)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(toIban(target, "30"))).andExpect(status().isBadRequest());
        transfer(TestUsers.customer(alice), "abc", toIban(target, "30")).andExpect(status().isBadRequest());
        assertBalances("100.00", "0.00");
    }

    @Test
    @Timeout(value = 90, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void AC7_shouldNeverOverdrawWithFiftyConcurrentTransfers() throws Exception {
        fund(source, "100");

        List<String> results = inParallel(50, i -> () -> {
            String response = content(transfer(alice, toIban(target, "10")).andExpect(status().isCreated()));
            return JsonPath.read(response, "$.status") + ":" + JsonPath.read(response, "$.rejectionCode");
        });

        assertThat(results).containsOnly("EXECUTED:null", "REJECTED:INSUFFICIENT_FUNDS");
        assertThat(results.stream().filter("EXECUTED:null"::equals)).hasSize(10);
        assertBalances("0.00", "100.00");
        assertThat(jdbc.sql("select status, count(*) from payments.transfer where customer_id = ? group by status")
                .param(customerId(source)).query((row, n) -> row.getString(1) + row.getInt(2)).list())
                .containsExactlyInAnyOrder("EXECUTED10", "REJECTED40");
    }

    @Test
    void shouldAuditRejectedTransfer() throws Exception {
        String id = idOf(transfer(alice, toIban(target, "30")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED")));
        assertThat(audited("TransferRejected", id)).contains("INSUFFICIENT_FUNDS");
    }

    @ParameterizedTest
    @CsvSource({"0,EUR", "-5,EUR", "1.005,EUR", "abc,EUR", "10,USD", "10,''"})
    void AC8_shouldRefuseInvalidAmount(String amount, String currency) throws Exception {
        refused(alice, toIban(target, amount).replace("\"EUR\"", "\"" + currency + "\""), 400, "VALIDATION_ERROR");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"type\":\"CARD\"}", "{\"type\":\"IBAN\"}", "{\"type\":\"POCKET\"}", "null"})
    void AC8_shouldRefuseInvalidTarget(String invalid) throws Exception {
        transfer(alice, "{\"sourceAccountId\":\"%s\",\"target\":%s,\"amount\":{\"amount\":\"1\",\"currency\":\"EUR\"}}"
                .formatted(source, invalid)).andExpect(status().isBadRequest());
    }

    @Test
    void AC9_shouldEnforceTheRollingDailyLimit() throws Exception {
        fund(source, "5000");
        refused(alice, toIban(target, "2000.01"), 422, "DAILY_LIMIT_EXCEEDED");
        for (int i = 0; i < 4; i++) {
            transfer(alice, toIban(target, "500")).andExpect(jsonPath("$.status").value("EXECUTED"));
        }
        refused(alice, toIban(target, "0.01"), 422, "DAILY_LIMIT_EXCEEDED");
        assertBalances("3000.00", "2000.00");

        // Un virement sort de la fenêtre au bout de 24 h.
        jdbc.sql("""
                update payments.transfer set executed_at = executed_at - interval '24 hours'
                where id = (select id from payments.transfer where customer_id = ? limit 1)""")
                .param(customerId(source)).update();
        transfer(alice, toIban(target, "500")).andExpect(jsonPath("$.status").value("EXECUTED"));
        refused(alice, toIban(target, "0.01"), 422, "DAILY_LIMIT_EXCEEDED");
    }

    /** SPEC-006, AC-6 : le total d'un virement groupé compte dans le même plafond. */
    @Test
    void AC9_shouldCountBulkTransfersInTheDailyLimit() throws Exception {
        fund(source, "5000");
        for (String executedAt : List.of("now()", "now() - interval '24 hours'")) {
            jdbc.sql("""
                    insert into payments.bulk_transfer (id, customer_id, source_ledger_account_id, total_amount, currency,
                    status, line_count, journal_entry_id, created_at, executed_at, version)
                    values (?, ?, ?, 1600, 'EUR', 'EXECUTED', 2, ?, now(), %s, 0)""".formatted(executedAt))
                    .params(UUID.randomUUID(), customerId(source), ledgerAccount(source), UUID.randomUUID()).update();
        }
        refused(alice, toIban(target, "400.01"), 422, "DAILY_LIMIT_EXCEEDED");
        transfer(alice, toIban(target, "400")).andExpect(jsonPath("$.status").value("EXECUTED"));
    }

    @Test
    void AC9_shouldHoldTheLimitWithConcurrentTransfers() throws Exception {
        fund(source, "5000");
        List<Integer> statuses = inParallel(8, i -> () -> transfer(alice, toIban(target, "500"))
                .andReturn().getResponse().getStatus());
        assertThat(statuses).containsOnly(201, 422);
        assertBalances("3000.00", "2000.00");
    }

    @Test
    void AC10_shouldWaitForAnOtpAboveTheThreshold() throws Exception {
        fund(source, "1000");
        transfer(alice, toIban(target, "500")).andExpect(jsonPath("$.status").value("EXECUTED"));

        String id = pendingId(transfer(alice, toIban(target, "500.01"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        containsString("insufficient_user_authentication")))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("acr_values=\"otp\""))));
        assertBalances("500.00", "500.00");
        assertThat(audited("TransferPendingSca", id)).contains("500.01");

        fund(source, "100");
        confirm(TestUsers.customer(alice), id).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.transferId").value(id));
        assertBalances("600.00", "500.00");

        // Double clic sur la confirmation.
        assertThat(inParallel(4, i -> () -> JsonPath.<String>read(content(
                confirm(TestUsers.strongCustomer(alice), id).andExpect(status().isOk())), "$.status")))
                .containsOnly("EXECUTED");
        assertBalances("99.99", "1000.01");
    }

    @Test
    void AC10_shouldExecuteAtOnceWhenTheSessionAlreadyUsedAnOtp() throws Exception {
        fund(source, "1000");
        transfer(TestUsers.strongCustomer(alice), UUID.randomUUID().toString(), toIban(target, "600"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("EXECUTED"));
        assertBalances("400.00", "600.00");
    }

    @Test
    void AC10_shouldAcceptTheSameKeyBeforeAndAfterTheOtp() throws Exception {
        fund(source, "2000");
        String id = pendingId(transfer(alice, toIban(target, "600")));
        String other = pendingId(transfer(alice, toIban(target, "700")));
        String key = UUID.randomUUID().toString();

        confirm(TestUsers.customer(alice), key, id).andExpect(status().isUnauthorized());
        String first = content(confirm(TestUsers.strongCustomer(alice), key, id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED")));
        assertThat(content(confirm(TestUsers.strongCustomer(alice), key, id).andExpect(status().isOk())))
                .isEqualTo(first);
        confirm(TestUsers.strongCustomer(alice), key, other).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        mvc.perform(post(TRANSFERS + "/" + other + "/confirm").with(TestUsers.strongCustomer(alice)).with(csrf()))
                .andExpect(status().isBadRequest());
        assertBalances("1400.00", "600.00");
    }

    @Test
    void AC10_shouldApplyOtpAndLimitBetweenOwnAccounts() throws Exception {
        fund(source, "5000");
        String savings = savingsAccount(alice);
        transfer(alice, toOwnAccount(source, null, savings, "500")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EXECUTED"))
                .andExpect(jsonPath("$.targetName").value("Compte épargne"));

        String id = pendingId(transfer(alice, toOwnAccount(source, null, savings, "1500")));
        confirmed(id, "EXECUTED", null);

        refused(alice, toIban(target, "0.01"), 422, "DAILY_LIMIT_EXCEEDED");
        assertThat(balances.balanceOf(ledgerAccount(savings))).isEqualTo(Money.of("2000", "EUR"));
        assertBalances("3000.00", "0.00");
    }

    @Test
    void AC10_shouldCheckEverythingAgainOnConfirmation() throws Exception {
        String unfunded = pendingId(transfer(alice, toIban(target, "600")));
        confirmed(unfunded, "REJECTED", "INSUFFICIENT_FUNDS");

        fund(source, "5000");
        String overLimit = pendingId(transfer(alice, toIban(target, "1900")));
        transfer(alice, toIban(target, "500")).andExpect(jsonPath("$.status").value("EXECUTED"));
        confirmed(overLimit, "REJECTED", "DAILY_LIMIT_EXCEEDED");

        String closed = pendingId(transfer(alice, toIban(target, "600")));
        setStatus(target, "CLOSED");
        confirmed(closed, "REJECTED", "BENEFICIARY_NOT_FOUND");
        setStatus(target, "ACTIVE");

        String frozen = pendingId(transfer(alice, toIban(target, "600")));
        setStatus(source, "FROZEN");
        confirmed(frozen, "REJECTED", "ACCOUNT_NOT_ACTIVE");
        assertBalances("4500.00", "500.00");
    }

    @Test
    void AC10_shouldExpirePendingTransferAfterTenMinutes() throws Exception {
        fund(source, "2000");
        String late = pendingId(transfer(alice, toIban(target, "600")));
        String swept = pendingId(transfer(alice, toIban(target, "600")));
        String recent = pendingId(transfer(alice, toIban(target, "600")));
        for (String id : List.of(late, swept)) {
            jdbc.sql("update payments.transfer set created_at = created_at - interval '10 minutes' where id = ?")
                    .param(UUID.fromString(id)).update();
        }
        confirmed(late, "EXPIRED", null);
        housekeeping.expirePendingTransfers();
        confirmed(swept, "EXPIRED", null);
        confirmed(recent, "EXECUTED", null);
        for (String id : List.of(late, swept)) {
            audited("TransferExpired", id);
        }
        assertBalances("1400.00", "600.00");
    }

    @Test
    void AC11_shouldMoveMoneyToAndFromPocketsWithoutOtpNorLimit() throws Exception {
        fund(source, "3000");
        String pocket = pocket(alice, source);
        transfer(alice, toPocket(source, pocket, "2500")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EXECUTED"));
        assertThat(pocketBalance(pocket)).isEqualTo("2500.00");
        transfer(alice, toOwnAccount(source, pocket, source, "2100")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("EXECUTED"));
        assertBalances("2600.00", "0.00");
        assertThat(jdbc.sql("select distinct type from ledger.journal_entry where reference_id in "
                        + "(select id from payments.transfer where customer_id = ?)")
                .param(customerId(source)).query(String.class).list()).containsExactly("POCKET_MOVE");

        // Ils n'entament pas le plafond, mais une pocket ne sert pas à le contourner.
        refused(alice, body(source, pocket, iban(target), "2000.01"), 422, "DAILY_LIMIT_EXCEEDED");
        transfer(alice, body(source, pocket, iban(target), "400")).andExpect(jsonPath("$.status").value("EXECUTED"));
        pendingId(transfer(alice, toIban(target, "1600")));
    }

    @Test
    void AC11_shouldNeverLeaveMoneyInAClosedPocket() throws Exception {
        fund(source, "100");
        for (int i = 0; i < 8; i++) {
            String pocket = pocket(alice, source);
            List<Integer> statuses = inParallel(2, call -> () -> (call == 0
                    ? transfer(alice, toPocket(source, pocket, "1"))
                    : mvc.perform(post("/api/v1/accounts/" + source + "/pockets/" + pocket + "/close")
                            .with(TestUsers.customer(alice)).with(csrf()))).andReturn().getResponse().getStatus());
            // Soit le virement passe et la clôture est refusée, soit l'inverse.
            assertThat(statuses).isIn(List.of(201, 409), List.of(422, 200));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"FROZEN", "CLOSED"})
    void AC12_shouldRefuseInactiveSource(String status) throws Exception {
        fund(source, "100");
        String pocket = pocket(alice, source);
        setStatus(source, status);
        refused(alice, toIban(target, "10"), 422, "ACCOUNT_NOT_ACTIVE");
        refused(alice, toPocket(source, pocket, "10"), 422, "ACCOUNT_NOT_ACTIVE");
        refused(alice, body(source, pocket, iban(target), "10"), 422, "ACCOUNT_NOT_ACTIVE");
        assertBalances("100.00", "0.00");
    }

    @Test
    void AC12_shouldRefuseOwnFrozenAccountAsTarget() throws Exception {
        fund(source, "100");
        String savings = savingsAccount(alice);
        setStatus(savings, "FROZEN");
        refused(alice, toOwnAccount(source, null, savings, "10"), 422, "ACCOUNT_NOT_ACTIVE");
        refused(alice, toIban(savings, "10"), 422, "ACCOUNT_NOT_ACTIVE");
        assertBalances("100.00", "0.00");
    }

    @Test
    void shouldRefusePocketFromAnotherOwnAccount() throws Exception {
        String savings = savingsAccount(alice);
        String pocket = pocket(alice, source);
        refused(alice, body(savings, pocket, iban(target), "10"), 404, "POCKET_NOT_FOUND");
    }

    @Test
    void shouldAuditRefusedRequest() throws Exception {
        refused(alice, body(source, null, "FR7630006000011234567890189", "10"), 422, "BENEFICIARY_NOT_FOUND");
        String payload = await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = 'TransferRefused' "
                                + "and payload ->> 'customerId' = ?")
                        .param(customerId(source).toString()).query(String.class).list(),
                rows -> rows.size() == 1).getFirst();
        assertThat(payload).contains("BENEFICIARY_NOT_FOUND").doesNotContain("0189");
    }

    @Test
    void AC13_shouldRefuseUnknownOrClosedBeneficiary() throws Exception {
        fund(source, "100");
        refused(alice, body(source, null, "FR7630006000011234567890189", "10"), 422, "BENEFICIARY_NOT_FOUND");
        refused(alice, body(source, null, "pas un iban", "10"), 422, "BENEFICIARY_NOT_FOUND");
        refused(alice, body(source, null, "FR76\\u0000", "10"), 422, "BENEFICIARY_NOT_FOUND");
        setStatus(target, "CLOSED");
        refused(alice, toIban(target, "10"), 422, "BENEFICIARY_NOT_FOUND");
        // Le blocage du compte d'un tiers ne doit pas se voir : le crédit passe.
        setStatus(target, "FROZEN");
        String spaced = iban(target).toLowerCase().replaceAll(".{4}", "$0 ");
        transfer(alice, body(source, null, spaced, "10")).andExpect(jsonPath("$.status").value("EXECUTED"));
        assertBalances("90.00", "10.00");
    }

    @Test
    void shouldRefuseTheSameAccount() throws Exception {
        fund(source, "100");
        refused(alice, toIban(source, "10"), 422, "SAME_ACCOUNT");
        refused(alice, toOwnAccount(source, null, source, "10"), 422, "SAME_ACCOUNT");
    }

    @Test
    void AC6_shouldForgetKeysAfterADay() throws Exception {
        fund(source, "100");
        String old = UUID.randomUUID().toString();
        String recent = UUID.randomUUID().toString();
        for (String key : List.of(old, recent)) {
            transfer(TestUsers.customer(alice), key, toIban(target, "10")).andExpect(status().isCreated());
        }
        jdbc.sql("update payments.idempotency_key set created_at = now() - interval '25 hours' where key = ?")
                .param(UUID.fromString(old)).update();
        housekeeping.forgetOldResponses();
        assertThat(jdbc.sql("select key from payments.idempotency_key where customer_id = ?")
                .param(customerId(source)).query(UUID.class).list()).containsExactly(UUID.fromString(recent));
    }

    @Test
    void shouldPublishTheContractOfTheSpec() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['" + TRANSFERS + "'].post.parameters[?(@.name=='Idempotency-Key')].required")
                        .value(true))
                .andExpect(jsonPath("$.paths['" + TRANSFERS + "'].post.responses.keys()")
                        .value(org.hamcrest.Matchers.hasItems("201", "400", "401", "404", "422")))
                .andExpect(jsonPath("$.components.schemas.TransferTarget.oneOf.length()").value(3))
                .andExpect(jsonPath("$.paths['" + TRANSFERS + "/{transferId}'].get").exists())
                .andExpect(jsonPath("$.paths['" + TRANSFERS + "/{transferId}/confirm'].post").exists());
    }

    // ---------- appels ----------

    private ResultActions transfer(String subject, String body) throws Exception {
        return transfer(TestUsers.customer(subject), UUID.randomUUID().toString(), body);
    }

    private ResultActions transfer(RequestPostProcessor user, String key, String body) throws Exception {
        return mvc.perform(post(TRANSFERS).with(user).with(csrf()).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions confirm(RequestPostProcessor user, String id) throws Exception {
        return confirm(user, UUID.randomUUID().toString(), id);
    }

    private ResultActions confirm(RequestPostProcessor user, String key, String id) throws Exception {
        return mvc.perform(post(TRANSFERS + "/" + id + "/confirm").with(user).with(csrf())
                .header("Idempotency-Key", key));
    }

    private void confirmed(String id, String status, String rejectionCode) throws Exception {
        confirm(TestUsers.strongCustomer(alice), id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.rejectionCode").value(rejectionCode));
    }

    /** Refus immédiat : aucun virement enregistré. */
    private void refused(String subject, String body, int status, String code) throws Exception {
        int before = countTransfers();
        transfer(subject, body).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
        assertThat(countTransfers()).isEqualTo(before);
    }

    private String toIban(String account, String amount) {
        return body(source, null, iban(account), amount);
    }

    private static String body(String account, String pocket, String iban, String amount) {
        return body(account, pocket, "{\"type\":\"IBAN\",\"iban\":\"" + iban + "\"}", amount, "Loyer");
    }

    private static String toPocket(String account, String pocket, String amount) {
        return body(account, null, "{\"type\":\"POCKET\",\"pocketId\":\"" + pocket + "\"}", amount, "Loyer");
    }

    private static String toOwnAccount(String account, String pocket, String own, String amount) {
        return body(account, pocket, "{\"type\":\"OWN_ACCOUNT\",\"accountId\":\"" + own + "\"}", amount, "Loyer");
    }

    private static String body(String account, String pocket, String target, String amount, String label) {
        return """
                {"sourceAccountId":"%s","sourcePocketId":%s,"target":%s,
                "amount":{"amount":"%s","currency":"EUR"},"label":"%s"}"""
                .formatted(account, pocket == null ? null : "\"" + pocket + "\"", target, amount, label);
    }

    private static String content(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(content(result), "$.id");
    }

    private static String pendingId(ResultActions result) throws Exception {
        return JsonPath.read(content(result.andExpect(status().isUnauthorized())), "$.transferId");
    }

    private static <T> List<T> inParallel(int count, IntFunction<Callable<T>> calls) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> pending = new ArrayList<>();
        List<T> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            for (int i = 0; i < count; i++) {
                Callable<T> call = calls.apply(i);
                pending.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            for (Future<T> result : pending) {
                results.add(result.get(60, TimeUnit.SECONDS));
            }
        }
        return results;
    }

    // ---------- données ----------

    private String checkingAccount(String subject) throws Exception {
        String accounts = await().atMost(Duration.ofSeconds(10)).until(
                () -> content(mvc.perform(get("/api/v1/accounts").with(TestUsers.customer(subject)))),
                json -> JsonPath.<Integer>read(json, "$.length()") > 0);
        return JsonPath.read(accounts, "$[0].id");
    }

    private String pocket(String subject, String account) throws Exception {
        return idOf(mvc.perform(post("/api/v1/accounts/" + account + "/pockets").with(TestUsers.customer(subject))
                .with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + UUID.randomUUID() + "\"}")).andExpect(status().isCreated()));
    }

    private String savingsAccount(String subject) throws Exception {
        return idOf(mvc.perform(post("/api/v1/accounts").with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated()));
    }

    private static String masked(String iban) {
        return iban.substring(0, 4) + " **** **** **** **** ***" + iban.substring(23, 24) + " " + iban.substring(24);
    }

    private void fund(String account, String amount) {
        UUID bank = ledger.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);
        ledger.post(new NewJournalEntry(JournalEntryType.OTHER, "TEST", UUID.randomUUID(), null,
                List.of(new PostingLine(bank, Money.of("-" + amount, "EUR")),
                        new PostingLine(ledgerAccount(account), Money.of(amount, "EUR"))), Map.of()));
    }

    private void assertBalances(String expectedSource, String expectedTarget) {
        assertThat(List.of(balances.balanceOf(ledgerAccount(source)), balances.balanceOf(ledgerAccount(target))))
                .containsExactly(Money.of(expectedSource, "EUR"), Money.of(expectedTarget, "EUR"));
    }

    private String pocketBalance(String pocket) {
        return balances.balanceOf(jdbc.sql("select ledger_account_id from accounts.pocket where id = ?")
                .param(UUID.fromString(pocket)).query(UUID.class).single()).amount().toPlainString();
    }

    private UUID ledgerAccount(String account) {
        return column(account, "ledger_account_id", UUID.class);
    }

    private UUID customerId(String account) {
        return column(account, "customer_id", UUID.class);
    }

    private String iban(String account) {
        return column(account, "iban", String.class);
    }

    private <T> T column(String account, String name, Class<T> type) {
        return jdbc.sql("select " + name + " from accounts.account where id = ?").param(UUID.fromString(account))
                .query(type).single();
    }

    private void setStatus(String account, String status) {
        jdbc.sql("update accounts.account set status = ? where id = ?").params(status, UUID.fromString(account))
                .update();
    }

    private int countTransfers() {
        return jdbc.sql("select count(*) from payments.transfer").query(Integer.class).single();
    }

    private String audited(String type, String transferId) {
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = ? "
                                + "and payload ->> 'transferId' = ? and actor_type = 'HUMAN'")
                        .params(type, transferId).query(String.class).list(),
                rows -> rows.size() == 1).getFirst();
    }
}
