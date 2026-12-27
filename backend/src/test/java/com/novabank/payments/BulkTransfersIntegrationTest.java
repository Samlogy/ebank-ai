package com.novabank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** SPEC-006 : de l'API jusqu'au ledger. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BulkTransfersIntegrationTest {

    private static final String BULK = "/api/v1/bulk-transfers";
    private static final String UNKNOWN_IBAN = "FR7630006000011234567890189";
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
    private String third;

    @BeforeEach
    void openAccounts() throws Exception {
        alice = "alice-" + UUID.randomUUID();
        bob = "bob-" + UUID.randomUUID();
        source = checkingAccount(alice);
        target = checkingAccount(bob);
        third = checkingAccount("carol-" + UUID.randomUUID());
    }

    // ---------- exécution ----------

    @Test
    void AC1_shouldPostOneLedgerEntryForTheWholeBulk() throws Exception {
        fund(source, "100");
        String savings = savingsAccount(alice);
        String id = idOf(create(alice, body(line(target, "30"), line(third, "20.50"), line(savings, "9")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("EXECUTED"))
                .andExpect(jsonPath("$.total.amount").value("59.50")).andExpect(jsonPath("$.label").value("Voyage"))
                .andExpect(jsonPath("$.executedAt").exists()).andExpect(jsonPath("$.rejectionCode").isEmpty())
                .andExpect(jsonPath("$.lines.length()").value(3))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1))
                .andExpect(jsonPath("$.lines[1].amount.amount").value("20.50"))
                .andExpect(jsonPath("$.lines[1].label").value("Repas"))
                .andExpect(jsonPath("$.lines[*].status").value(contains("EXECUTED", "EXECUTED", "EXECUTED"))));

        assertBalances("40.50", "30.00", "20.50");
        assertThat(jdbc.sql("""
                select e.type || ':' || e.description || ':' || count(*) || ':' || count(*) filter (where p.amount < 0)
                from ledger.journal_entry e join ledger.posting p on p.journal_entry_id = e.id
                where e.reference_type = 'BULK_TRANSFER' and e.reference_id = ? group by e.id""")
                .param(UUID.fromString(id)).query(String.class).list()).containsExactly("TRANSFER:Voyage:4:1");
        assertThat(audited("BulkTransferExecuted", id)).contains("59.50", ledgerAccount(third).toString())
                .doesNotContain("Voyage", "Repas", iban(target));

        String read = content(mvc.perform(get(BULK + "/" + id).with(TestUsers.customer(alice)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.lines[2].status").value("EXECUTED")));
        assertThat(read).doesNotContain(iban(target));
    }

    @Test
    void AC1_shouldAcceptFiftyLines() throws Exception {
        fund(source, "100");
        create(TestUsers.strongCustomer(alice), key(), body(repeat(50, target, "1"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines.length()").value(50)).andExpect(jsonPath("$.lines[49].lineNo").value(50));
        assertBalances("50.00", "50.00", "0.00");
    }

    @Test
    void AC1_shouldShowOneDebitAndOneCreditPerBeneficiaryInTheHistory() throws Exception {
        fund(source, "100");
        create(alice, body(line(target, "30"), line(third, "20"))).andExpect(status().isCreated());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            mvc.perform(get("/api/v1/transactions?direction=OUT").with(TestUsers.customer(alice)))
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andExpect(jsonPath("$.items[0].label").value("Virement groupé (2)"))
                    .andExpect(jsonPath("$.items[0].amount.amount").value("50.00"));
            mvc.perform(get("/api/v1/transactions").with(TestUsers.customer(bob)))
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andExpect(jsonPath("$.items[0].label").value("Voyage"))
                    .andExpect(jsonPath("$.items[0].amount.amount").value("30.00"));
        });
    }

    /** Les deux libellés sont facultatifs. Celui d'une ligne n'est que pour l'émetteur. */
    @Test
    void AC1_shouldNotShowTheLabelOfALineToTheBeneficiary() throws Exception {
        fund(source, "100");
        String body = body(line(target, "30"), line(third, "20").replace(",\"label\":\"Repas\"", ""))
                .replace("\"label\":\"Voyage\",", "");
        create(alice, body).andExpect(jsonPath("$.status").value("EXECUTED")).andExpect(jsonPath("$.label").isEmpty())
                .andExpect(jsonPath("$.lines[0].label").value("Repas"))
                .andExpect(jsonPath("$.lines[1].label").isEmpty());
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                mvc.perform(get("/api/v1/transactions").with(TestUsers.customer(bob)))
                        .andExpect(jsonPath("$.items[0].label").value("Virement")));
    }

    @Test
    void AC2_shouldExecuteNothingWhenOneLineIsInvalid() throws Exception {
        fund(source, "100");
        refused(body(line(target, "10"), line(target, "0"), line(source, "1"), rawLine(UNKNOWN_IBAN, "1.005"),
                        rawLine("FR76\\u0000", "1")), 422, "INVALID_LINES")
                .andExpect(jsonPath("$.errors[*].field").value(
                        contains("lines[1].amount", "lines[2].iban", "lines[3].iban", "lines[3].amount",
                                "lines[4].iban")))
                .andExpect(jsonPath("$.errors[*].code").value(
                        contains("INVALID_AMOUNT", "SAME_ACCOUNT", "BENEFICIARY_NOT_FOUND", "TOO_MANY_DECIMALS",
                                "BENEFICIARY_NOT_FOUND")));
        assertBalances("100.00", "0.00", "0.00");
        assertThat(refusals("INVALID_LINES")).singleElement().asString().contains("\"unknownBeneficiaries\": 2")
                .doesNotContain("0189");
    }

    @Test
    void AC2_shouldRefuseClosedBeneficiaryAndOwnFrozenAccount() throws Exception {
        fund(source, "100");
        String savings = savingsAccount(alice);
        setStatus(savings, "FROZEN");
        setStatus(target, "CLOSED");
        refused(body(line(target, "1"), line(savings, "1")), 422, "INVALID_LINES")
                .andExpect(jsonPath("$.errors[*].code").value(contains("BENEFICIARY_NOT_FOUND", "ACCOUNT_NOT_ACTIVE")));
        // Le blocage du compte d'un tiers ne doit pas se voir : le crédit passe.
        setStatus(target, "FROZEN");
        create(alice, body(line(target, "1"), line(third, "1"))).andExpect(jsonPath("$.status").value("EXECUTED"));
    }

    @Test
    void shouldCheckTheSourceAccount() throws Exception {
        fund(source, "100");
        String body = body(line(target, "1"), line(third, "1"));
        create(TestUsers.customer(bob), key(), body).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        preview(bob, body).andExpect(status().isNotFound());
        setStatus(source, "FROZEN");
        refused(body, 422, "ACCOUNT_NOT_ACTIVE");
        preview(alice, body).andExpect(status().isUnprocessableContent());
        assertThat(refusals("ACCOUNT_NOT_ACTIVE")).isNotEmpty();
        assertBalances("100.00", "0.00", "0.00");
    }

    @Test
    void AC3_shouldRejectTheWholeBulkWithoutFunds() throws Exception {
        fund(source, "49.99");
        String id = idOf(create(alice, body(line(target, "30"), line(third, "20"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionCode").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.lines[*].status").value(contains("REJECTED", "REJECTED"))));
        assertBalances("49.99", "0.00", "0.00");
        assertThat(entries(id)).isZero();
        assertThat(audited("BulkTransferRejected", id)).contains("INSUFFICIENT_FUNDS");
        assertSaved(id, "REJECTED", "INSUFFICIENT_FUNDS");
    }

    // ---------- code OTP ----------

    @Test
    void AC4_shouldWaitForAnOtpAboveTheThreshold() throws Exception {
        fund(source, "2000");
        create(alice, body(line(target, "250"), line(third, "250"))).andExpect(jsonPath("$.status").value("EXECUTED"));
        String id = pendingId(create(alice, body(line(target, "250"), line(third, "250.01"))));
        assertBalances("1500.00", "250.00", "250.00");
        assertThat(audited("BulkTransferPendingSca", id)).contains("500.01");
        mvc.perform(get(BULK + "/" + id).with(TestUsers.customer(alice)))
                .andExpect(jsonPath("$.lines[*].status").value(contains("PENDING_SCA", "PENDING_SCA")));

        confirm(TestUsers.customer(alice), key(), id).andExpect(status().isUnauthorized());
        assertThat(inParallel(4, i -> () -> JsonPath.<String>read(content(confirm(TestUsers.strongCustomer(alice), key(),
                id).andExpect(status().isOk())), "$.status"))).containsOnly("EXECUTED");
        assertBalances("999.99", "500.00", "500.01");
        assertThat(entries(id)).isOne();
    }

    @Test
    void AC4_shouldWaitForAnOtpAboveTenLines() throws Exception {
        fund(source, "100");
        create(alice, body(repeat(10, target, "1"))).andExpect(jsonPath("$.status").value("EXECUTED"));
        confirmed(pendingId(create(alice, body(repeat(11, target, "1")))), "EXECUTED", null);
        create(TestUsers.strongCustomer(alice), key(), body(repeat(11, target, "1")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("EXECUTED"));
        assertBalances("68.00", "32.00", "0.00");
    }

    @Test
    void AC4_shouldCheckEverythingAgainOnConfirmation() throws Exception {
        String big = body(line(target, "300"), line(third, "300"));
        confirmed(pendingId(create(alice, big)), "REJECTED", "INSUFFICIENT_FUNDS");

        fund(source, "5000");
        String overLimit = pendingId(create(alice, body(line(target, "900"), line(third, "900"))));
        create(alice, body(line(target, "200"), line(third, "200"))).andExpect(jsonPath("$.status").value("EXECUTED"));
        confirmed(overLimit, "REJECTED", "DAILY_LIMIT_EXCEEDED");

        String closed = pendingId(create(alice, big));
        setStatus(third, "CLOSED");
        confirmed(closed, "REJECTED", "BENEFICIARY_NOT_FOUND")
                .andExpect(jsonPath("$.lines[0].errorCode").isEmpty())
                .andExpect(jsonPath("$.lines[1].errorCode").value("BENEFICIARY_NOT_FOUND"));
        setStatus(third, "ACTIVE");

        // Un tiers bloqué entre-temps est crédité : le refus révélerait le blocage.
        String thirdFrozen = pendingId(create(alice, big));
        setStatus(third, "FROZEN");
        confirmed(thirdFrozen, "EXECUTED", null);
        setStatus(third, "ACTIVE");

        String frozen = pendingId(create(alice, big));
        setStatus(source, "FROZEN");
        confirmed(frozen, "REJECTED", "ACCOUNT_NOT_ACTIVE");
        assertBalances("4000.00", "500.00", "500.00");
    }

    @Test
    void AC4_shouldExpireAPendingBulkAfterTenMinutes() throws Exception {
        fund(source, "2000");
        String big = body(line(target, "300"), line(third, "300"));
        String late = pendingId(create(alice, big));
        String swept = pendingId(create(alice, big));
        String recent = pendingId(create(alice, big));
        for (String id : List.of(late, swept)) {
            jdbc.sql("update payments.bulk_transfer set created_at = created_at - interval '10 minutes' where id = ?")
                    .param(UUID.fromString(id)).update();
        }
        confirmed(late, "EXPIRED", null);
        housekeeping.expirePendingTransfers();
        assertThat(jdbc.sql("select status from payments.bulk_transfer where id = ?").param(UUID.fromString(swept))
                .query(String.class).single()).isEqualTo("EXPIRED");
        confirmed(recent, "EXECUTED", null);
        audited("BulkTransferExpired", swept);
        assertBalances("1400.00", "300.00", "300.00");
    }

    @Test
    void shouldHideABulkFromOtherCustomersIncludingTheBeneficiaries() throws Exception {
        fund(source, "1000");
        String id = pendingId(create(alice, body(line(target, "300"), line(third, "300"))));
        mvc.perform(get(BULK + "/" + id).with(TestUsers.customer(bob))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BULK_TRANSFER_NOT_FOUND"));
        confirm(TestUsers.strongCustomer(bob), key(), id).andExpect(status().isNotFound());
        assertBalances("1000.00", "0.00", "0.00");
    }

    // ---------- idempotence et plafond ----------

    @Test
    void AC5_shouldReplayTheSameResponseWithoutPayingTwice() throws Exception {
        fund(source, "100");
        String key = key();
        List<String> responses = inParallel(6, i -> () -> content(create(TestUsers.customer(alice), key,
                body(line(target, "10"), line(third, i % 2 == 0 ? "20" : "20.00"))).andExpect(status().isCreated())));
        assertThat(responses).containsOnly(responses.getFirst());
        assertBalances("70.00", "10.00", "20.00");

        String savings = savingsAccount(alice);
        for (String other : List.of(body(line(target, "10"), line(third, "21")),
                bodyFrom(savings, line(target, "10"), line(third, "20")),
                body(line(target, "10"), line(third, "20"), line(third, "1")),
                body(line(third, "10"), line(target, "20")),
                body(line(target, "10"), line(third, "20")).replace("Voyage", "Autre"),
                body(line(target, "10"), line(third, "20")).replace("Repas", "Autre"))) {
            create(TestUsers.customer(alice), key, other).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        }
        assertBalances("70.00", "10.00", "20.00");
    }

    /** Un libellé qui change de ligne est une autre demande : l'empreinte ne doit pas ignorer les absents. */
    @Test
    void AC5_shouldNoticeALabelMovedToAnotherLine() throws Exception {
        fund(source, "100");
        String key = key();
        String unlabelled = line(target, "10").replace(",\"label\":\"Repas\"", "");
        create(TestUsers.customer(alice), key, body(line(target, "10"), unlabelled)).andExpect(status().isCreated());
        create(TestUsers.customer(alice), key, body(unlabelled, line(target, "10")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void AC5_shouldReplayARejectedResponseEvenOnceFunded() throws Exception {
        String key = key();
        String body = body(line(target, "10"), line(third, "20"));
        String rejected = content(create(TestUsers.customer(alice), key, body)
                .andExpect(jsonPath("$.status").value("REJECTED")));
        fund(source, "100");
        assertThat(content(create(TestUsers.customer(alice), key, body).andExpect(status().isCreated())))
                .isEqualTo(rejected);
        assertBalances("100.00", "0.00", "0.00");
    }

    @Test
    void AC5_shouldReplayPendingAndConfirmedResponses() throws Exception {
        fund(source, "2000");
        String big = body(line(target, "300"), line(third, "300"));
        String createKey = key();
        String id = pendingId(create(TestUsers.customer(alice), createKey, big));
        assertThat(pendingId(create(TestUsers.customer(alice), createKey, big))).isEqualTo(id);

        // La même clé ressert après la saisie du code.
        String confirmKey = key();
        confirm(TestUsers.customer(alice), confirmKey, id).andExpect(status().isUnauthorized());
        String first = content(confirm(TestUsers.strongCustomer(alice), confirmKey, id).andExpect(status().isOk()));
        assertThat(content(confirm(TestUsers.strongCustomer(alice), confirmKey, id))).isEqualTo(first);
        String other = pendingId(create(alice, big));
        confirm(TestUsers.strongCustomer(alice), confirmKey, other).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertBalances("1400.00", "300.00", "300.00");
    }

    @Test
    void AC6_shouldCountTheTotalInTheDailyLimit() throws Exception {
        fund(source, "5000");
        refused(body(line(target, "1000"), line(third, "1000.01")), 422, "DAILY_LIMIT_EXCEEDED");
        create(TestUsers.strongCustomer(alice), key(), body(line(target, "900"), line(third, "900")))
                .andExpect(jsonPath("$.status").value("EXECUTED"));
        // Le plafond est commun aux virements simples, dans les deux sens.
        simpleTransfer("200.01").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
        simpleTransfer("100").andExpect(status().isCreated());
        refused(body(line(target, "50"), line(third, "50.01")), 422, "DAILY_LIMIT_EXCEEDED");
        create(alice, body(line(target, "50"), line(third, "50"))).andExpect(jsonPath("$.status").value("EXECUTED"));
        assertBalances("3000.00", "1050.00", "950.00");
    }

    @Test
    void AC6_shouldHoldTheLimitWithConcurrentBulksAndTransfers() throws Exception {
        fund(source, "5000");
        List<Integer> statuses = inParallel(8, i -> () -> (i % 2 == 0
                ? create(alice, body(line(target, "250"), line(third, "250"))) : simpleTransfer("500"))
                .andReturn().getResponse().getStatus());
        assertThat(statuses).containsOnly(201, 422);
        assertThat(statuses.stream().filter(status -> status == 201)).hasSize(4);
        assertThat(balances.balanceOf(ledgerAccount(source))).isEqualTo(Money.of("3000", "EUR"));
    }

    // ---------- prévisualisation ----------

    @Test
    void AC7_shouldAcceptTheSameBeneficiaryTwiceWithAWarning() throws Exception {
        fund(source, "100");
        String body = body(line(target, "10"), line(target, "5"));
        preview(alice, body).andExpect(status().isOk()).andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.warnings[0].field").value("lines[1].iban"))
                .andExpect(jsonPath("$.warnings[0].code").value("DUPLICATE_BENEFICIARY"));
        String id = idOf(create(alice, body).andExpect(jsonPath("$.status").value("EXECUTED")));
        assertBalances("85.00", "15.00", "0.00");
        // Un crédit par ligne, sans les fusionner : le libellé de l'historique les compte.
        assertThat(jdbc.sql("""
                select count(*) from ledger.posting p join ledger.journal_entry e on e.id = p.journal_entry_id
                where e.reference_id = ?""").param(UUID.fromString(id)).query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void AC8_shouldPreviewWithoutCreatingAnything() throws Exception {
        fund(source, "100");
        int before = countBulks();
        preview(alice, body(line(target, "10"), line(third, "5.50"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value("15.50")).andExpect(jsonPath("$.fees.amount").value("0.00"))
                .andExpect(jsonPath("$.warnings").isEmpty()).andExpect(jsonPath("$.errors").isEmpty());
        preview(alice, body(line(target, "10"), rawLine(UNKNOWN_IBAN, "-1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value("10.00"))
                .andExpect(jsonPath("$.errors[*].field").value(contains("lines[1].iban", "lines[1].amount")));
        assertThat(countBulks()).isEqualTo(before);
        assertBalances("100.00", "0.00", "0.00");
        // Une prévisualisation teste elle aussi des IBAN : elle laisse la même trace.
        assertThat(refusals("INVALID_LINES")).singleElement().asString().contains("\"unknownBeneficiaries\": 1");
    }

    // ---------- charge ----------

    @Test
    @Timeout(value = 180, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void shouldNeverOverdrawNorDeadlockWithTwentyConcurrentBulksOfFiftyLines() throws Exception {
        fund(source, "500");
        List<String> accounts = new ArrayList<>(List.of(target, third));
        for (int i = 0; i < 8; i++) {
            accounts.add(checkingAccount("dave-" + UUID.randomUUID()));
        }
        String[] lines = IntStream.range(0, 50).mapToObj(i -> line(accounts.get(i % 10), "1")).toArray(String[]::new);

        List<String> results = inParallel(20, i -> () -> {
            String response = content(create(TestUsers.strongCustomer(alice), key(), body(lines))
                    .andExpect(status().isCreated()));
            return JsonPath.read(response, "$.status") + ":" + JsonPath.read(response, "$.rejectionCode");
        });

        assertThat(results).containsOnly("EXECUTED:null", "REJECTED:INSUFFICIENT_FUNDS");
        assertThat(results.stream().filter("EXECUTED:null"::equals)).hasSize(10);
        assertBalances("0.00", "50.00", "50.00");
    }

    /** Deux clients qui se paient l'un l'autre : sans ordre commun des verrous, ils se bloqueraient (ADR-0012). */
    @Test
    @Timeout(value = 90, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void shouldNotDeadlockWithCrossedBulks() throws Exception {
        fund(source, "100");
        fund(target, "100");
        List<Integer> statuses = inParallel(20, i -> () -> (i % 2 == 0
                ? create(TestUsers.customer(alice), key(), body(line(target, "1"), line(third, "1")))
                : create(TestUsers.customer(bob), key(), bodyFrom(target, line(third, "1"), line(source, "1"))))
                .andReturn().getResponse().getStatus());
        assertThat(statuses).containsOnly(201);
        assertBalances("90.00", "90.00", "20.00");
    }

    // ---------- appels ----------

    private ResultActions create(String subject, String body) throws Exception {
        return create(TestUsers.customer(subject), key(), body);
    }

    private ResultActions create(RequestPostProcessor user, String key, String body) throws Exception {
        return mvc.perform(post(BULK).with(user).with(csrf()).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions preview(String subject, String body) throws Exception {
        return mvc.perform(post(BULK + "/preview").with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions confirm(RequestPostProcessor user, String key, String id) throws Exception {
        return mvc.perform(post(BULK + "/" + id + "/confirm").with(user).with(csrf()).header("Idempotency-Key", key));
    }

    private ResultActions confirmed(String id, String status, String rejectionCode) throws Exception {
        ResultActions result = confirm(TestUsers.strongCustomer(alice), key(), id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.rejectionCode").value(rejectionCode));
        // Le ledger annule la transaction quand il refuse : annoncé refusé, le lot ne doit pas rester en attente.
        assertSaved(id, status, rejectionCode);
        audited(switch (status) {
            case "EXECUTED" -> "BulkTransferExecuted";
            case "REJECTED" -> "BulkTransferRejected";
            default -> "BulkTransferExpired";
        }, id);
        return result;
    }

    private void assertSaved(String id, String status, String rejectionCode) throws Exception {
        mvc.perform(get(BULK + "/" + id).with(TestUsers.customer(alice))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.rejectionCode").value(rejectionCode));
    }

    /** Refus immédiat : aucun lot enregistré. */
    private ResultActions refused(String body, int status, String code) throws Exception {
        int before = countBulks();
        ResultActions result = create(alice, body).andExpect(status().is(status))
                .andExpect(jsonPath("$.code").value(code));
        assertThat(countBulks()).isEqualTo(before);
        return result;
    }

    private ResultActions simpleTransfer(String amount) throws Exception {
        return mvc.perform(post("/api/v1/transfers").with(TestUsers.customer(alice)).with(csrf())
                .header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"sourceAccountId":"%s","target":{"type":"IBAN","iban":"%s"},
                        "amount":{"amount":"%s","currency":"EUR"}}""".formatted(source, iban(target), amount)));
    }

    private String body(String... lines) {
        return bodyFrom(source, lines);
    }

    private static String bodyFrom(String account, String... lines) {
        return "{\"sourceAccountId\":\"%s\",\"label\":\"Voyage\",\"lines\":[%s]}"
                .formatted(account, String.join(",", lines));
    }

    private String line(String account, String amount) {
        return rawLine(iban(account), amount);
    }

    private static String rawLine(String iban, String amount) {
        return "{\"iban\":\"%s\",\"amount\":{\"amount\":\"%s\",\"currency\":\"EUR\"},\"label\":\"Repas\"}"
                .formatted(iban, amount);
    }

    private String[] repeat(int count, String account, String amount) {
        return IntStream.range(0, count).mapToObj(i -> line(account, amount)).toArray(String[]::new);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static String content(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(content(result), "$.id");
    }

    private static String pendingId(ResultActions result) throws Exception {
        return JsonPath.read(content(result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"))), "$.bulkTransferId");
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
                results.add(result.get(120, TimeUnit.SECONDS));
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

    private String savingsAccount(String subject) throws Exception {
        return idOf(mvc.perform(post("/api/v1/accounts").with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SAVINGS\"}"))
                .andExpect(status().isCreated()));
    }

    private void fund(String account, String amount) {
        UUID bank = ledger.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);
        ledger.post(new NewJournalEntry(JournalEntryType.OTHER, "TEST", UUID.randomUUID(), null,
                List.of(new PostingLine(bank, Money.of("-" + amount, "EUR")),
                        new PostingLine(ledgerAccount(account), Money.of(amount, "EUR"))), Map.of()));
    }

    private void assertBalances(String expectedSource, String expectedTarget, String expectedThird) {
        assertThat(List.of(source, target, third)).extracting(account -> balances.balanceOf(ledgerAccount(account)))
                .containsExactly(Money.of(expectedSource, "EUR"), Money.of(expectedTarget, "EUR"),
                        Money.of(expectedThird, "EUR"));
    }

    private UUID ledgerAccount(String account) {
        return column(account, "ledger_account_id", UUID.class);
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

    private int countBulks() {
        return jdbc.sql("select count(*) from payments.bulk_transfer").query(Integer.class).single();
    }

    private int entries(String bulkId) {
        return jdbc.sql("select count(*) from ledger.journal_entry where reference_id = ?")
                .param(UUID.fromString(bulkId)).query(Integer.class).single();
    }

    private String audited(String type, String bulkId) {
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = ? "
                                + "and payload ->> 'bulkTransferId' = ? and actor_type = 'HUMAN'")
                        .params(type, bulkId).query(String.class).list(),
                rows -> rows.size() == 1).getFirst();
    }

    private List<String> refusals(String code) {
        UUID customer = column(source, "customer_id", UUID.class);
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = 'BulkTransferRefused' "
                                + "and actor_id = ? and payload ->> 'code' = ?")
                        .params(customer, code).query(String.class).list(),
                rows -> !rows.isEmpty());
    }
}
