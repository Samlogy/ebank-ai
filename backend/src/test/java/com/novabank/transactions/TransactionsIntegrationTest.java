package com.novabank.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerHistory;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.shared.api.Money;
import com.novabank.transactions.api.events.TransactionRecorded;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** SPEC-005 : de l'écriture du ledger jusqu'à l'API. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TransactionsIntegrationTest.Recorder.class})
class TransactionsIntegrationTest {

    private static final String TRANSACTIONS = "/api/v1/transactions";
    private static final String REBUILD = "/api/v1/admin/transactions/rebuild";
    private static final Currency EUR = Currency.getInstance("EUR");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    LedgerCommands ledger;

    @Autowired
    LedgerHistory history;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    Recorder recorder;

    private String alice;
    private String bob;
    private String account;
    private String other;
    private UUID bank;

    @TestConfiguration
    static class Recorder {

        final BlockingQueue<TransactionRecorded> published = new LinkedBlockingQueue<>();

        @EventListener
        void on(TransactionRecorded event) {
            published.add(event);
        }
    }

    @BeforeEach
    void openAccounts() throws Exception {
        alice = "alice-" + UUID.randomUUID();
        bob = "bob-" + UUID.randomUUID();
        account = checkingAccount(alice);
        other = checkingAccount(bob);
        bank = ledger.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);
    }

    // ---------- projection ----------

    @Test
    void AC1_shouldRecordOneLinePerCustomer() throws Exception {
        post(JournalEntryType.OTHER, "Dépôt", bank, ledgerAccount(account), "100", Map.of());
        UUID reference = UUID.randomUUID();
        UUID entry = post(JournalEntryType.TRANSFER, reference, "Loyer mars", ledgerAccount(account),
                ledgerAccount(other), "30", Map.of());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(countLines(entry)).isEqualTo(2);
            assertThat(countEvents(entry)).isEqualTo(2);
        });
        list(alice, "").andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].direction").value("OUT"))
                .andExpect(jsonPath("$.items[0].amount.amount").value("30.00"))
                .andExpect(jsonPath("$.items[0].label").value("Loyer mars"))
                .andExpect(jsonPath("$.items[0].type").value("TRANSFER"))
                .andExpect(jsonPath("$.items[0].accountId").value(account))
                .andExpect(jsonPath("$.items[0].counterpartyName").value("Bob Durand"))
                .andExpect(jsonPath("$.items[0].counterpartyIbanMasked").value(masked(other)))
                .andExpect(jsonPath("$.items[0].reference.type").value("TEST"))
                .andExpect(jsonPath("$.items[0].reference.id").value(reference.toString()))
                .andExpect(jsonPath("$.items[1].counterpartyName").value("NovaBank"));
        list(bob, "").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].direction").value("IN"))
                .andExpect(jsonPath("$.items[0].accountId").value(other))
                .andExpect(jsonPath("$.items[0].counterpartyName").value("Alice Martin"))
                .andExpect(jsonPath("$.items[0].counterpartyIbanMasked").value(masked(account)));
    }

    @Test
    void AC1_shouldNotDuplicateAReplayedEvent() throws Exception {
        UUID entry = post(JournalEntryType.CARD_PAYMENT, null, bank, ledgerAccount(account), "12.50",
                Map.of(NewJournalEntry.MERCHANT, "Boulangerie Paul"));
        awaitLines(entry, 1);
        String before = content(list(alice, ""));
        LedgerEntryPosted posted = history(entry);
        transactions.executeWithoutResult(status -> events.publishEvent(posted));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(countEvents(entry)).isEqualTo(2));
        assertThat(content(list(alice, ""))).isEqualTo(before);
    }

    @Test
    void AC1_shouldNameExternalCounterpartiesAndPockets() throws Exception {
        fund("1000");
        String pocket = pocket(alice, account);
        awaitLines(post(JournalEntryType.CARD_PAYMENT, null, ledgerAccount(account), bank, "20",
                Map.of(NewJournalEntry.MERCHANT, "Carrefour")), 1);
        awaitLines(post(JournalEntryType.SALARY, "Salaire mars", bank, ledgerAccount(account), "2500",
                Map.of(NewJournalEntry.COUNTERPARTY, "Ateliers Durand")), 1);
        awaitLines(post(JournalEntryType.POCKET_MOVE, null, ledgerAccount(account), pocketLedgerAccount(pocket), "50",
                Map.of()), 2);

        list(alice, "&q=Carrefour").andExpect(jsonPath("$.items[0].merchant").value("Carrefour"))
                .andExpect(jsonPath("$.items[0].label").value("Paiement par carte"))
                .andExpect(jsonPath("$.items[0].type").value("CARD_PAYMENT"));
        list(alice, "&q=Durand").andExpect(jsonPath("$.items[0].counterpartyName").value("Ateliers Durand"))
                .andExpect(jsonPath("$.items[0].merchant").isEmpty());
        list(alice, "&minAmount=50&maxAmount=50&direction=OUT").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].pocketId").isEmpty())
                .andExpect(jsonPath("$.items[0].counterpartyName").value("Vacances"));
        list(alice, "&minAmount=50&maxAmount=50&direction=IN").andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].pocketId").value(pocket))
                .andExpect(jsonPath("$.items[0].accountId").value(account))
                .andExpect(jsonPath("$.items[0].counterpartyName").value("Compte courant"));
    }

    @Test
    void AC1_shouldNameTheCounterpartyWithMoreThanTwoPostings() {
        fund("1000");
        UUID mine = ledgerAccount(account);
        UUID theirs = ledgerAccount(other);
        UUID fee = ledger.post(entry(JournalEntryType.TRANSFER, Map.of(), line(mine, "-31"), line(theirs, "30"),
                line(bank, "1")));
        UUID third = pocketOf(alice, account);
        UUID split = ledger.post(entry(JournalEntryType.TRANSFER, Map.of(), line(mine, "-30"), line(theirs, "20"),
                line(third, "10")));
        awaitLines(fee, 2);
        awaitLines(split, 3);
        assertThat(counterparties(fee)).containsExactlyInAnyOrder("OUT:Bob Durand", "IN:Alice Martin");
        assertThat(counterparties(split)).containsExactlyInAnyOrder("OUT:Plusieurs comptes", "IN:Alice Martin",
                "IN:Compte courant");
    }

    /** SPEC-006 : une ligne pour le client débité, une par bénéficiaire, même avec deux crédits sur le même compte. */
    @Test
    void AC1_shouldShowABulkTransferAsOneDebitAndOneCreditPerBeneficiary() {
        fund("1000");
        UUID mine = ledgerAccount(account);
        UUID theirs = ledgerAccount(other);
        UUID third = pocketOf(alice, account);
        UUID bulk = ledger.post(new NewJournalEntry(JournalEntryType.TRANSFER, NewJournalEntry.BULK_TRANSFER,
                UUID.randomUUID(), "Voyage", List.of(line(mine, "-60"), line(theirs, "10"), line(theirs, "20"),
                        line(third, "30")), Map.of()));
        awaitLines(bulk, 3);
        assertThat(labels(bulk)).containsExactlyInAnyOrder("OUT:60:Virement groupé (3):Plusieurs comptes",
                "IN:30:Voyage:Alice Martin", "IN:30:Voyage:Compte courant");

        UUID reversal = ledger.reverse(bulk);
        awaitLines(reversal, 3);
        assertThat(labels(reversal)).containsExactlyInAnyOrder(
                "IN:60:Annulation : Virement groupé (3):Plusieurs comptes",
                "OUT:30:Annulation : Voyage:Alice Martin", "OUT:30:Annulation : Voyage:Compte courant");
    }

    private List<String> labels(UUID entry) {
        return jdbc.sql("""
                        select direction || ':' || trunc(amount) || ':' || label || ':' || counterparty_name
                        from transactions.transaction_view where ledger_entry_id = ?""")
                .param(entry).query(String.class).list();
    }

    @Test
    void AC1_shouldNotBlockTheHistoryOnALongOrMissingName() {
        fund("100");
        jdbc.sql("update customers.customer set first_name = repeat('é', 255), last_name = repeat('n', 255) where id = ?")
                .param(customerId(account)).update();
        jdbc.sql("update customers.customer set first_name = null, last_name = null where id = ?")
                .param(customerId(other)).update();
        UUID entry = post(JournalEntryType.TRANSFER, null, ledgerAccount(account), ledgerAccount(other), "1", Map.of());
        awaitLines(entry, 2);
        // Jamais l'identifiant de connexion.
        assertThat(counterparties(entry)).containsExactlyInAnyOrder("OUT:Client NovaBank", "IN:" + "é".repeat(255));
    }

    @Test
    void AC1_shouldShowAReversalAsANewLine() throws Exception {
        fund("100");
        UUID entry = post(JournalEntryType.FEE, "Frais de tenue", ledgerAccount(account), bank, "5", Map.of());
        awaitLines(entry, 1);
        awaitLines(ledger.reverse(entry), 1);
        list(alice, "").andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].label").value("Annulation : Frais de tenue"))
                .andExpect(jsonPath("$.items[0].type").value("OTHER"))
                .andExpect(jsonPath("$.items[0].direction").value("IN"));
    }

    // ---------- liste ----------

    @Test
    void AC2_shouldPageThroughOwnTransactionsWithoutGapNorDuplicate() throws Exception {
        insert(account, 25, "2026-03-01T10:00:00Z", "0 seconds");
        insert(other, 3, "2026-03-01T10:00:00Z", "0 seconds");
        List<String> ids = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            String page = content(list(alice, "&accountId=" + account + "&limit=10"
                    + (cursor == null ? "" : "&cursor=" + cursor)).andExpect(status().isOk()));
            ids.addAll(JsonPath.read(page, "$.items[*].id"));
            cursor = JsonPath.read(page, "$.nextCursor");
            pages++;
        } while (cursor != null);

        // Toutes à la même seconde : seul l'identifiant départage.
        assertThat(pages).isEqualTo(3);
        assertThat(ids).hasSize(25).doesNotHaveDuplicates();
        list(bob, "&accountId=" + account).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        list(alice, "&accountId=" + other).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void AC2_shouldSortByDateDescendingAndDefaultToThirty() throws Exception {
        insert(account, 40, "2026-03-01T10:00:00Z", "1 hour");
        String page = content(list(alice, ""));
        List<String> dates = JsonPath.read(page, "$.items[*].bookedAt");
        assertThat(dates).hasSize(30).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(JsonPath.<String>read(page, "$.nextCursor")).isNotNull();
    }

    @Test
    void AC3_shouldCombineEveryFilter() throws Exception {
        // Une seule ligne respecte tout ; chacune des autres échoue sur un seul filtre.
        String savings = savingsAccount(alice);
        line(account, "IN", "50", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(savings, "IN", "50", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(account, "OUT", "50", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(account, "IN", "49.99", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(account, "IN", "60.01", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(account, "IN", "50", "Loyers de mars", "Agence Foncière", "FOOD", "2026-03-10T12:00:00Z");
        line(account, "IN", "50", "Courses", "Agence Foncière", "HOUSING", "2026-03-10T12:00:00Z");
        line(account, "IN", "50", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-09T22:59:59Z");
        line(account, "IN", "50", "Loyers de mars", "Agence Foncière", "HOUSING", "2026-03-10T23:00:00Z");

        // « loyer » au singulier trouve « Loyers ».
        String filters = "&accountId=" + account
                + "&from=2026-03-10&to=2026-03-10&direction=IN&minAmount=50&maxAmount=60&category=HOUSING&q=loyer";
        list(alice, filters).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].bookedAt").value("2026-03-10T12:00:00Z"));
        list(alice, "").andExpect(jsonPath("$.items.length()").value(9));
    }

    @ParameterizedTest
    @CsvSource({"foncière,1", "FONC,1", "100%,1", "%,1", "_,0", "zzz,0", "'agence loyers',1", "le,0", "' ',2"})
    void AC3_shouldSearchLabelAndCounterparty(String text, int expected) throws Exception {
        line(account, "IN", "50", "Loyers de mars", "Agence Foncière", null, "2026-03-10T12:00:00Z");
        line(account, "OUT", "5", "Remise 100%", "Cinéma", null, "2026-03-10T12:00:00Z");
        mvc.perform(get(TRANSACTIONS).queryParam("q", text).with(TestUsers.customer(alice)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"from=2026-03-02&to=2026-03-01", "from=2024-01-01&to=2026-01-02", "from=hier", "limit=101",
            "limit=0", "minAmount=-1", "maxAmount=1.005", "minAmount=1e3", "minAmount=10&maxAmount=5", "direction=UP",
            "cursor=abc", "accountId=abc", "q=\0"})
    void AC4_shouldRefuseInvalidFilters(String query) throws Exception {
        list(alice, "&" + query).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").exists());
        if (!query.startsWith("limit") && !query.startsWith("cursor")) {
            mvc.perform(get(TRANSACTIONS + "/export.csv?" + query).with(TestUsers.customer(alice)).accept("text/csv"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void AC5_shouldHideTheTransactionOfAnotherCustomer() throws Exception {
        UUID id = line(account, "IN", "50", "Loyers", "Agence", null, "2026-03-10T12:00:00Z");
        mvc.perform(get(TRANSACTIONS + "/" + id).with(TestUsers.customer(alice))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString())).andExpect(jsonPath("$.label").value("Loyers"));
        for (Object hidden : List.of(id, UUID.randomUUID())) {
            mvc.perform(get(TRANSACTIONS + "/" + hidden).with(TestUsers.customer(bob)))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
        }
    }

    // ---------- export ----------

    @Test
    void AC6_shouldExportForAFrenchSpreadsheet() throws Exception {
        line(account, "OUT", "1234.56", "Achat \"rouge\"; bleu", "Café", "FOOD", "2026-03-10T23:30:00Z");
        line(account, "IN", "10", "=HYPERLINK(1)", "@Bob", null, "2026-03-09T12:00:00Z");
        line(account, "IN", "10", "Hors période", "Bob", null, "2026-01-09T12:00:00Z");
        line(other, "IN", "10", "Secret", "Bob", null, "2026-03-09T12:00:00Z");

        byte[] csv = mvc.perform(get(TRANSACTIONS + "/export.csv?from=2026-03-01&to=2026-03-31").with(TestUsers.customer(alice)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"transactions.csv\""))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(Arrays.copyOf(csv, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        assertThat(new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8)).isEqualTo("""
                Date;Libellé;Contrepartie;IBAN de la contrepartie;Type;Catégorie;Montant;Devise\r
                2026-03-11;"Achat ""rouge""; bleu";"Café";;OTHER;"FOOD";-1234,56;EUR\r
                2026-03-09;"'=HYPERLINK(1)";"'@Bob";;OTHER;;10,00;EUR\r
                """);
        String audited = await().atMost(Duration.ofSeconds(10)).until(
                () -> jdbc.sql("select payload::text from audit.audit_event where type = 'TransactionsExported' "
                        + "and actor_id = ?").param(customerId(account)).query(String.class).list(),
                rows -> rows.size() == 1).getFirst();
        assertThat(audited).contains("2026-02-28T23:00:00Z");
    }

    @Test
    void AC6_shouldStopAtTenThousandLines() throws Exception {
        insert(account, 10_050, "2026-03-01T10:00:00Z", "1 second");
        List<String> lines = content(mvc.perform(get(TRANSACTIONS + "/export.csv")
                .with(TestUsers.customer(alice)))).lines().toList();
        assertThat(lines).hasSize(10_001).doesNotHaveDuplicates();
        // Les plus récentes d'abord.
        assertThat(lines.get(1)).contains("Ligne 10050\"");
        assertThat(lines.getLast()).contains("Ligne 51\"");
    }

    // ---------- reconstruction ----------

    @Test
    void shouldRebuildFromTheLedgerWithoutLosingWhatItDoesNotKnow() throws Exception {
        fund("1000");
        UUID paid = post(JournalEntryType.CARD_PAYMENT, null, ledgerAccount(account), bank, "20",
                Map.of(NewJournalEntry.MERCHANT, "Carrefour"));
        UUID lost = post(JournalEntryType.TRANSFER, "Loyer", ledgerAccount(account), ledgerAccount(other), "30", Map.of());
        awaitLines(paid, 1);
        awaitLines(lost, 2);
        jdbc.sql("update transactions.transaction_view set category = 'FOOD', label = 'Faux' where ledger_entry_id = ?")
                .param(paid).update();
        // Salaire réparti sur deux comptes de la banque, et pocket renommée depuis : les noms d'origine restent.
        UUID salary = ledger.post(entry(JournalEntryType.SALARY, Map.of(NewJournalEntry.COUNTERPARTY, "Ateliers Durand"),
                line(bank, "-900"), line(ledger.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR),
                        "-100"), line(ledgerAccount(account), "1000")));
        UUID moved = post(JournalEntryType.POCKET_MOVE, null, ledgerAccount(account), pocketOf(alice, account), "5",
                Map.of());
        awaitLines(salary, 1);
        awaitLines(moved, 2);
        jdbc.sql("update accounts.pocket set name = 'Voiture' where account_id = ?").param(UUID.fromString(account))
                .update();
        String expected = content(list(alice, "")).replace("Faux", "Paiement par carte");
        assertThat(expected).contains("Ateliers Durand", "Vacances");
        int publishedBefore = countEvents(lost);
        jdbc.sql("delete from transactions.transaction_view where ledger_entry_id = ?").param(lost).update();

        for (int run = 0; run < 2; run++) {
            String result = content(mvc.perform(request(HttpMethod.POST, REBUILD).with(TestUsers.admin("admin-1")).with(csrf())).andExpect(status().isOk()));
            assertThat(JsonPath.<Integer>read(result, "$.entries")).isGreaterThanOrEqualTo(3);
        }

        assertThat(content(list(alice, ""))).isEqualTo(expected);
        assertThat(countLines(lost)).isEqualTo(2);
        assertThat(countEvents(lost)).isEqualTo(publishedBefore);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(
                jdbc.sql("select distinct actor_type || payload::text from audit.audit_event "
                        + "where type = 'TransactionsRebuilt'").query(String.class).list())
                .isNotEmpty().allMatch(row -> row.startsWith("HUMAN") && row.contains("admin-1")));
    }

    @Test
    void shouldReadEveryEntryOnceWhateverThePageSize() {
        fund("10");
        fund("10");
        List<UUID> read = new ArrayList<>();
        List<LedgerEntryPosted> page = history.entriesAfter(null, 1);
        while (!page.isEmpty()) {
            assertThat(page.getFirst().postings()).hasSizeGreaterThanOrEqualTo(2);
            read.add(page.getFirst().entryId());
            page = history.entriesAfter(page.getFirst().entryId(), 1);
        }
        assertThat(read).containsExactlyInAnyOrderElementsOf(
                jdbc.sql("select id from ledger.journal_entry").query(UUID.class).list());
    }

    @Test
    void shouldReserveTheRebuildToAdministrators() throws Exception {
        mvc.perform(request(HttpMethod.POST, REBUILD).with(csrf()).with(TestUsers.customer(alice))).andExpect(status().isForbidden());
        mvc.perform(request(HttpMethod.POST, REBUILD).with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    // ---------- performance ----------

    @Test
    void AC8_shouldSearchAHundredThousandLinesInLessThan150Milliseconds() throws Exception {
        insert(account, 100_000, "2025-01-01T00:00:00Z", "5 minutes");
        insert(other, 1_000, "2025-01-01T00:00:00Z", "5 minutes");
        String savings = savingsAccount(alice);
        insert(savings, 100, "2024-01-01T00:00:00Z", "5 minutes");
        jdbc.sql("vacuum analyze transactions.transaction_view").update();
        // Médiane de 7 appels à l'API, une fois la JVM chaude.
        String deep = content(list(alice, "&to=2025-02-01&limit=100"));
        for (String filters : List.of("", "&accountId=" + savings, "&accountId=" + account + "&direction=OUT&minAmount=10&maxAmount=90",
                "&from=2025-03-01&to=2025-03-31&category=FOOD", "&q=ligne 4242", "&q=introuvable", "&q=carref&direction=IN",
                "&category=ABSENT", "&cursor=" + JsonPath.<String>read(deep, "$.nextCursor"))) {
            long[] elapsed = new long[7];
            for (int i = 0; i < elapsed.length; i++) {
                long start = System.nanoTime();
                list(alice, filters).andExpect(status().isOk());
                elapsed[i] = System.nanoTime() - start;
            }
            Arrays.sort(elapsed);
            long median = elapsed[elapsed.length / 2] / 1_000_000;
            assertThat(median).as(filters).isLessThan(150);
        }

        UUID customer = customerId(account);
        // Un compte peu actif, derrière 100 000 lignes plus récentes du même client.
        assertPlan("transaction_by_account_idx", "customer_id = '" + customer + "' and account_id = '" + savings
                + "' order by booked_at desc, id desc limit 31");
        assertPlan("transaction_by_customer_idx", "customer_id = '" + customer
                + "' order by booked_at desc, id desc limit 31");
        // Bob a peu de lignes parmi beaucoup d'autres : PostgreSQL passe par les index de recherche.
        String search = "customer_id = '" + customerId(other) + "' and (search_vector @@ "
                + "plainto_tsquery('french', 'introuvable') or search_text like '%introuvable%') "
                + "order by booked_at desc, id desc limit 31";
        assertPlan("transaction_search_idx", search);
        assertPlan("transaction_trigram_idx", search);
    }

    @Test
    void shouldPublishTheContractOfTheSpec() throws Exception {
        String path = "$.paths['" + TRANSACTIONS + "'].get";
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(path + ".parameters[*].name").value(containsInAnyOrder(
                        "accountId", "from", "to", "direction", "minAmount", "maxAmount", "category", "q", "cursor",
                        "limit")))
                .andExpect(jsonPath("$.components.schemas.TransactionPage.properties.keys()")
                        .value(containsInAnyOrder("items", "nextCursor")))
                .andExpect(jsonPath("$.components.schemas.Transaction.properties.keys()").value(
                        containsInAnyOrder("id", "accountId", "pocketId", "direction", "amount",
                                "label", "counterpartyName", "counterpartyIbanMasked", "type", "category", "merchant",
                                "bookedAt", "reference")))
                .andExpect(jsonPath("$.paths['" + TRANSACTIONS + "/{transactionId}'].get").exists())
                .andExpect(jsonPath("$.paths['" + TRANSACTIONS + "/export.csv'].get").exists())
                .andExpect(jsonPath("$.paths['" + REBUILD + "'].post").exists());
    }

    // ---------- appels ----------

    private ResultActions list(String subject, String filters) throws Exception {
        return mvc.perform(get(TRANSACTIONS + "?" + filters).with(TestUsers.customer(subject)));
    }

    private static String content(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void assertPlan(String index, String condition) {
        assertThat(String.join("\n", jdbc.sql("explain select * from transactions.transaction_view where " + condition)
                .query(String.class).list())).contains(index).doesNotContain("Seq Scan");
    }

    // ---------- données ----------

    private UUID post(JournalEntryType type, String label, UUID from, UUID to, String amount,
            Map<String, String> metadata) {
        return post(type, UUID.randomUUID(), label, from, to, amount, metadata);
    }

    private UUID post(JournalEntryType type, UUID reference, String label, UUID from, UUID to, String amount,
            Map<String, String> metadata) {
        return ledger.post(new NewJournalEntry(type, "TEST", reference, label, List.of(
                new PostingLine(from, Money.of("-" + amount, "EUR")), new PostingLine(to, Money.of(amount, "EUR"))),
                metadata));
    }

    private static NewJournalEntry entry(JournalEntryType type, Map<String, String> metadata, PostingLine... lines) {
        return new NewJournalEntry(type, "TEST", UUID.randomUUID(), null, List.of(lines), metadata);
    }

    private static PostingLine line(UUID ledgerAccount, String amount) {
        return new PostingLine(ledgerAccount, Money.of(amount, "EUR"));
    }

    private List<String> counterparties(UUID entry) {
        return jdbc.sql("select direction || ':' || counterparty_name from transactions.transaction_view "
                + "where ledger_entry_id = ?").param(entry).query(String.class).list();
    }

    private UUID pocketOf(String subject, String account) {
        try {
            return pocketLedgerAccount(pocket(subject, account));
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private void fund(String amount) {
        awaitLines(post(JournalEntryType.OTHER, "Dépôt", bank, ledgerAccount(account), amount, Map.of()), 1);
    }

    private void awaitLines(UUID entry, int expected) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(countLines(entry)).isEqualTo(expected));
    }

    private int countLines(UUID entry) {
        return jdbc.sql("select count(*) from transactions.transaction_view where ledger_entry_id = ?").param(entry)
                .query(Integer.class).single();
    }

    private int countEvents(UUID entry) {
        List<UUID> ids = jdbc.sql("select id from transactions.transaction_view where ledger_entry_id = ?")
                .param(entry).query(UUID.class).list();
        return (int) recorder.published.stream().filter(event -> ids.contains(event.transactionId())).count();
    }

    private LedgerEntryPosted history(UUID entry) {
        List<LedgerEntryPosted> page = history.entriesAfter(new UUID(0, 0), Integer.MAX_VALUE);
        return page.stream().filter(posted -> posted.entryId().equals(entry)).findFirst().orElseThrow();
    }

    /** Lignes déjà projetées, sans passer par le ledger : seule la lecture est testée. */
    private void insert(String account, int count, String start, String step) throws Exception {
        jdbc.sql("""
                insert into transactions.transaction_view (id, customer_id, account_id, ledger_entry_id, ledger_account_id,
                    direction, amount, currency, label, counterparty_name, type, category, booked_at, reference_type,
                    reference_id)
                select gen_random_uuid(), :customer, :account, gen_random_uuid(), gen_random_uuid(),
                    case when n % 3 = 0 then 'IN' else 'OUT' end, 1 + n % 200, 'EUR', 'Ligne ' || n,
                    (array['Carrefour', 'Boulangerie Paul', 'SNCF', 'Netflix'])[1 + n % 4], 'CARD_PAYMENT',
                    case when n % 5 = 0 then 'FOOD' end, cast(:start as timestamptz) + n * cast(:step as interval),
                    'TEST', gen_random_uuid()
                from generate_series(1, :count) n""")
                .param("customer", customerId(account)).param("account", UUID.fromString(account)).param("start", start)
                .param("step", step).param("count", count).update();
    }

    private UUID line(String account, String direction, String amount, String label, String counterparty,
            String category, String bookedAt) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                insert into transactions.transaction_view (id, customer_id, account_id, ledger_entry_id, ledger_account_id,
                    direction, amount, currency, label, counterparty_name, type, category, booked_at, reference_type,
                    reference_id)
                values (?, ?, ?, gen_random_uuid(), gen_random_uuid(), ?, ?::numeric, 'EUR', ?, ?, 'OTHER', ?, ?, 'TEST',
                    gen_random_uuid())""")
                .params(id, customerId(account), UUID.fromString(account), direction, amount, label, counterparty,
                        category, OffsetDateTime.parse(bookedAt)).update();
        return id;
    }

    private String checkingAccount(String subject) throws Exception {
        String accounts = await().atMost(Duration.ofSeconds(10)).until(
                () -> content(mvc.perform(get("/api/v1/accounts").with(TestUsers.customer(subject)))),
                json -> JsonPath.<Integer>read(json, "$.length()") > 0);
        return JsonPath.read(accounts, "$[0].id");
    }

    private String savingsAccount(String subject) throws Exception {
        return create(subject, "/api/v1/accounts", "{\"type\":\"SAVINGS\"}");
    }

    private String pocket(String subject, String account) throws Exception {
        return create(subject, "/api/v1/accounts/" + account + "/pockets", "{\"name\":\"Vacances\"}");
    }

    private String create(String subject, String path, String body) throws Exception {
        return JsonPath.read(content(mvc.perform(request(HttpMethod.POST, path).with(TestUsers.customer(subject)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isCreated())), "$.id");
    }

    private UUID ledgerAccount(String account) {
        return column(account, "ledger_account_id", UUID.class);
    }

    private UUID pocketLedgerAccount(String pocket) {
        return jdbc.sql("select ledger_account_id from accounts.pocket where id = ?").param(UUID.fromString(pocket))
                .query(UUID.class).single();
    }

    private UUID customerId(String account) {
        return column(account, "customer_id", UUID.class);
    }

    private String masked(String account) {
        String iban = column(account, "iban", String.class);
        return iban.substring(0, 4) + " **** **** **** **** ***" + iban.charAt(23) + " " + iban.substring(24);
    }

    private <T> T column(String account, String name, Class<T> type) {
        return jdbc.sql("select " + name + " from accounts.account where id = ?").param(UUID.fromString(account))
                .query(type).single();
    }
}
