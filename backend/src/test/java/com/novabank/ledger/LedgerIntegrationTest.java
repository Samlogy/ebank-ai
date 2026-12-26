package com.novabank.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.awaitility.Awaitility.await;

import com.novabank.TestcontainersConfiguration;
import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.shared.api.BusinessException;
import com.novabank.shared.api.Money;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionTemplate;

/** SPEC-004, partie ledger. Passe uniquement par {@code ledger.api} : l'implémentation reste libre. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class LedgerIntegrationTest {

    private static final Currency EUR = Currency.getInstance("EUR");

    @Autowired
    LedgerCommands commands;

    @Autowired
    LedgerQueries queries;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    ApplicationEvents events;

    @Test
    void shouldOpenAccountWithZeroBalance() {
        UUID owner = UUID.randomUUID();
        UUID account = commands.openLedgerAccount(LedgerOwnerType.POCKET, owner, EUR);

        assertThat(jdbc.sql("select owner_id from ledger.ledger_account where id = ? and owner_type = 'POCKET'")
                .param(account).query(UUID.class).list()).containsExactly(owner);
        assertThat(queries.balanceOf(account)).isEqualTo(eur("0"));
        assertThat(projectedBalance(account)).isEqualByComparingTo("0");
    }

    /** Montants signés des postings ; {@code USD} remplace la devise du dernier. */
    @ParameterizedTest
    @CsvSource({"-10 9.99,EUR", "-10 10 0.01,EUR", "10 10,EUR", "10,EUR", "'',EUR", "-10 10,USD", "0 0,EUR", "-10 10 0,EUR"})
    void AC1_shouldRefuseUnbalancedEntry(String amounts, String lastCurrency) {
        UUID reference = UUID.randomUUID();
        List<UUID> accounts = List.of(funded("100"), funded("100"), funded("100"));
        String[] signed = amounts.isEmpty() ? new String[0] : amounts.split(" ");
        List<PostingLine> postings = new ArrayList<>();
        for (int i = 0; i < signed.length; i++) {
            String currency = i == signed.length - 1 ? lastCurrency : "EUR";
            postings.add(new PostingLine(accounts.get(i), Money.of(signed[i], currency)));
        }

        assertRefused("ENTRY_NOT_BALANCED", () -> commands.post(entry(reference, postings)));

        assertNothingPersisted(reference);
        assertThat(queries.balancesOf(Set.copyOf(accounts)).values()).containsOnly(eur("100"));
    }

    @Test
    void shouldRefuseUnknownAccount() {
        UUID reference = UUID.randomUUID();
        UUID source = funded("100");
        assertRefused("LEDGER_ACCOUNT_NOT_FOUND",
                () -> commands.post(entry(reference, move(source, UUID.randomUUID(), "10"))));
        assertNothingPersisted(reference);
        assertThat(queries.balanceOf(source)).isEqualTo(eur("100"));
    }

    @Test
    void AC2_shouldKeepProjectionEqualToTheSumOfPostings() {
        List<UUID> accounts = List.of(funded("5000"), funded("5000"), funded("5000"), funded("5000"));
        Random random = new Random(42);
        for (int i = 0; i < 40; i++) {
            List<UUID> shuffled = new ArrayList<>(accounts);
            Collections.shuffle(shuffled, random);
            String cents = BigDecimal.valueOf(1 + random.nextInt(10_000), 2).toPlainString();
            commands.post(entry(UUID.randomUUID(), move(shuffled.get(0), shuffled.get(1), cents)));
        }

        Map<UUID, Money> balances = queries.balancesOf(Set.copyOf(accounts));
        assertThat(balances).containsOnlyKeys(accounts);
        for (UUID account : accounts) {
            BigDecimal recomputed = sumOfPostings(account);
            assertThat(projectedBalance(account)).isEqualByComparingTo(recomputed);
            assertThat(balances.get(account).amount()).isEqualByComparingTo(recomputed);
            assertThat(queries.balanceOf(account)).isEqualTo(balances.get(account));
        }
        assertThat(balances.values().stream().reduce(eur("0"), Money::add)).isEqualTo(eur("20000"));
    }

    @Test
    void AC2_shouldPostOneDebitWithSeveralCredits() {
        UUID source = funded("100");
        UUID first = account();
        UUID second = account();
        commands.post(entry(UUID.randomUUID(), List.of(new PostingLine(source, eur("-30")),
                new PostingLine(first, eur("10")), new PostingLine(second, eur("20")))));
        assertThat(queries.balancesOf(Set.of(source, first, second)))
                .isEqualTo(Map.of(source, eur("70"), first, eur("10"), second, eur("20")));
    }

    @ParameterizedTest
    @CsvSource({
            "update ledger.journal_entry set description = 'x', journal_entry",
            "delete from ledger.journal_entry, journal_entry",
            "truncate ledger.journal_entry cascade, journal_entry",
            "update ledger.posting set amount = 1, posting",
            "delete from ledger.posting, posting",
            "truncate ledger.posting, posting",
            "update ledger.ledger_account set owner_type = 'BANK_INTERNAL', ledger_account",
            "delete from ledger.ledger_account, ledger_account",
            "delete from ledger.ledger_balance, ledger_balance",
            "truncate ledger.ledger_balance, ledger_balance"})
    void AC3_shouldRefuseToAlterTheLedger(String sql, String table) {
        // Le nom de la table prouve que c'est bien son trigger qui refuse.
        assertThatThrownBy(() -> jdbc.sql(sql).update()).hasMessageContaining("refused on ledger." + table);
    }

    @Test
    void AC4_shouldReverseWithNewLinkedEntry() {
        UUID source = funded("100");
        UUID target = account();
        UUID original = commands.post(entry(UUID.randomUUID(), move(source, target, "30")));

        UUID reversal = commands.reverse(original);

        assertThat(reversal).isNotEqualTo(original);
        assertThat(jdbc.sql("select reversal_of from ledger.journal_entry where id = ? and type = 'REVERSAL'")
                .param(reversal).query(UUID.class).list()).containsExactly(original);
        assertThat(postings(original)).isEqualTo(Map.of(source, eur("-30"), target, eur("30")));
        assertThat(postings(reversal)).isEqualTo(Map.of(source, eur("30"), target, eur("-30")));
        assertThat(queries.balancesOf(Set.of(source, target)))
                .isEqualTo(Map.of(source, eur("100"), target, eur("0")));
    }

    @Test
    void AC4_shouldReverseOnlyOnce() {
        UUID source = funded("100");
        UUID original = commands.post(entry(UUID.randomUUID(), move(source, account(), "30")));
        commands.reverse(original);

        assertRefused("ENTRY_ALREADY_REVERSED", () -> commands.reverse(original));
        assertRefused("ENTRY_NOT_FOUND", () -> commands.reverse(UUID.randomUUID()));
        assertThat(queries.balanceOf(source)).isEqualTo(eur("100"));
    }

    @Test
    void AC4_shouldReverseOnlyOnceWithConcurrentRequests() throws Exception {
        UUID source = funded("100");
        UUID target = account();
        UUID original = commands.post(entry(UUID.randomUUID(), move(source, target, "30")));
        // Assez pour deux extournes : seul le contrôle peut refuser la seconde.
        commands.post(entry(UUID.randomUUID(), move(source, target, "70")));

        List<String> results = inParallel(8, i -> () -> commands.reverse(original));

        assertThat(results).containsOnly("OK", "ENTRY_ALREADY_REVERSED");
        assertThat(results.stream().filter("OK"::equals)).hasSize(1);
        assertThat(queries.balanceOf(source)).isEqualTo(eur("30"));
    }

    @Test
    void AC4_shouldRefuseToReverseMoneyAlreadySpent() {
        UUID source = funded("100");
        UUID target = account();
        UUID original = commands.post(entry(UUID.randomUUID(), move(source, target, "30")));
        commands.post(entry(UUID.randomUUID(), move(target, account(), "0.01")));

        assertRefused("INSUFFICIENT_FUNDS", () -> commands.reverse(original));
        assertThat(queries.balancesOf(Set.of(source, target)))
                .isEqualTo(Map.of(source, eur("70"), target, eur("29.99")));
    }

    @Test
    void shouldRefuseAnotherCurrencyThanTheAccount() {
        UUID source = funded("100");
        assertRefused("CURRENCY_MISMATCH", () -> commands.post(entry(UUID.randomUUID(), List.of(
                new PostingLine(source, Money.of("-10", "USD")), new PostingLine(account(), Money.of("10", "USD"))))));
    }

    @Test
    void shouldNotShowZeroForAnUnknownAccount() {
        assertThatThrownBy(() -> queries.balanceOf(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldLetOnlyTheBankGoBelowZero() {
        UUID customer = funded("100");
        UUID reference = UUID.randomUUID();
        assertRefused("INSUFFICIENT_FUNDS",
                () -> commands.post(entry(reference, move(customer, account(), "100.01"))));
        assertNothingPersisted(reference);

        commands.post(entry(UUID.randomUUID(), move(customer, account(), "100")));
        assertThat(queries.balanceOf(customer)).isEqualTo(eur("0"));

        UUID bank = commands.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);
        commands.post(entry(UUID.randomUUID(), move(bank, account(), "50")));
        assertThat(queries.balanceOf(bank)).isEqualTo(eur("-50"));
    }

    /** Le virement et son écriture doivent réussir ou échouer ensemble. */
    @Test
    void shouldJoinTheTransactionOfTheCaller() {
        UUID reference = UUID.randomUUID();
        UUID source = funded("100");
        UUID target = account();
        transactions.executeWithoutResult(status -> {
            commands.post(entry(reference, move(source, target, "30")));
            status.setRollbackOnly();
        });
        assertNothingPersisted(reference);
        assertThat(queries.balanceOf(source)).isEqualTo(eur("100"));
    }

    /** Sinon un crédit déjà appliqué pourrait être validé sans son débit. */
    @Test
    void shouldCondemnTheTransactionEvenWhenTheCallerCatchesTheRefusal() {
        UUID source = funded("10");
        UUID target = account();
        assertThatThrownBy(() -> transactions.executeWithoutResult(status ->
                assertRefused("INSUFFICIENT_FUNDS",
                        () -> commands.post(entry(UUID.randomUUID(), move(source, target, "30"))))))
                .isInstanceOf(UnexpectedRollbackException.class);
        assertThat(queries.balancesOf(Set.of(source, target)))
                .isEqualTo(Map.of(source, eur("10"), target, eur("0")));
    }

    @Test
    void shouldPublishEveryEntry() {
        UUID source = funded("100");
        UUID reference = UUID.randomUUID();
        List<PostingLine> postings = move(source, account(), "30");
        UUID posted = commands.post(new NewJournalEntry(JournalEntryType.CARD_PAYMENT, "CARD", reference,
                "Boulangerie", postings, Map.of("merchant", "Au bon pain")));
        UUID reversal = commands.reverse(posted);

        LedgerEntryPosted event = published(posted);
        assertThat(event.type()).isEqualTo(JournalEntryType.CARD_PAYMENT);
        assertThat(event.referenceType()).isEqualTo("CARD");
        assertThat(event.referenceId()).isEqualTo(reference);
        assertThat(event.description()).isEqualTo("Boulangerie");
        assertThat(event.postings()).containsExactlyInAnyOrderElementsOf(postings);
        assertThat(event.metadata()).isEqualTo(Map.of("merchant", "Au bon pain"));
        assertThat(event.occurredAt()).isNotNull();
        assertThat(event.reversalOf()).isNull();
        assertThat(event.toString()).doesNotContain("Boulangerie", "pain");
        assertThat(published(reversal).type()).isEqualTo(JournalEntryType.REVERSAL);
        assertThat(published(reversal).reversalOf()).isEqualTo(posted);
    }

    /** Même scénario que AC-7, au niveau du ledger. */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void AC7_shouldNeverOverdrawWithConcurrentDebits() throws Exception {
        UUID source = funded("100");
        UUID target = account();

        List<String> results = inParallel(50,
                i -> () -> commands.post(entry(UUID.randomUUID(), move(source, target, "10"))));

        assertThat(results).containsOnly("OK", "INSUFFICIENT_FUNDS");
        assertThat(results.stream().filter("OK"::equals)).hasSize(10);
        assertThat(queries.balanceOf(source)).isEqualTo(eur("0"));
        assertThat(queries.balanceOf(target)).isEqualTo(eur("100"));
        assertThat(sumOfPostings(source)).isEqualByComparingTo("0");
    }

    /**
     * Le test suivant ne provoque un interblocage que par chance ; celui-ci vérifie l'ordre lui-même.
     * Tant que le plus petit ID est pris ailleurs, l'écriture attend sans avoir verrouillé le plus grand.
     */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void AC7_shouldLockBalancesInIdOrder() throws Exception {
        // Lignes en base dans l'ordre inverse des ID, pour que l'ordre de lecture naturel soit le mauvais.
        UUID older = funded("100");
        UUID newer = funded("100");
        while (newer.toString().compareTo(older.toString()) > 0) {
            older = newer;
            newer = funded("100");
        }
        UUID largest = older;
        UUID held = newer;
        String lock = "select balance from ledger.ledger_balance where ledger_account_id = ? for update";
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<UUID> posted = transactions.execute(status -> {
                jdbc.sql(lock).param(held).query().singleRow();
                Future<UUID> waiting = executor.submit(
                        () -> commands.post(entry(UUID.randomUUID(), move(largest, held, "10"))));
                await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                        select count(*) from pg_stat_activity
                        where wait_event_type = 'Lock' and query like '%ledger_balance%'""")
                        .query(Integer.class).single() == 1);
                jdbc.sql(lock + " nowait").param(largest).query().singleRow();
                return waiting;
            });
            assertThat(posted.get(10, TimeUnit.SECONDS)).isNotNull();
        }
        assertThat(queries.balanceOf(held)).isEqualTo(eur("110"));
    }

    /** Écritures croisées entre deux comptes. */
    @Test
    @Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void AC7_shouldNotDeadlockOnCrossedEntries() throws Exception {
        UUID first = funded("1000");
        UUID second = funded("1000");

        List<String> results = inParallel(60, i -> () -> commands.post(entry(UUID.randomUUID(),
                i % 2 == 0 ? move(first, second, "1") : move(second, first, "1"))));

        assertThat(results).containsOnly("OK");
        assertThat(queries.balancesOf(Set.of(first, second)))
                .isEqualTo(Map.of(first, eur("1000"), second, eur("1000")));
    }

    private List<String> inParallel(int count, IntFunction<Runnable> actions) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> calls = new ArrayList<>();
        List<String> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            for (int i = 0; i < count; i++) {
                Runnable action = actions.apply(i);
                calls.add(executor.submit(() -> {
                    start.await();
                    try {
                        action.run();
                        return "OK";
                    } catch (BusinessException refused) {
                        return refused.code();
                    }
                }));
            }
            start.countDown();
            for (Future<String> call : calls) {
                results.add(call.get(50, TimeUnit.SECONDS));
            }
        }
        return results;
    }

    private UUID account() {
        return commands.openLedgerAccount(LedgerOwnerType.CUSTOMER_ACCOUNT, UUID.randomUUID(), EUR);
    }

    /** Compte client approvisionné depuis un compte de la banque. */
    private UUID funded(String amount) {
        UUID bank = commands.openLedgerAccount(LedgerOwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);
        UUID account = account();
        commands.post(entry(UUID.randomUUID(), move(bank, account, amount)));
        return account;
    }

    private static NewJournalEntry entry(UUID reference, List<PostingLine> postings) {
        return new NewJournalEntry(JournalEntryType.TRANSFER, "TRANSFER", reference, null, postings, Map.of());
    }

    private static List<PostingLine> move(UUID from, UUID to, String amount) {
        return List.of(new PostingLine(from, eur("-" + amount)), new PostingLine(to, eur(amount)));
    }

    private static Money eur(String amount) {
        return Money.of(amount, "EUR");
    }

    private static void assertRefused(String code, Runnable action) {
        BusinessException refused = catchThrowableOfType(BusinessException.class, action::run);
        assertThat(refused).as("refus %s attendu", code).isNotNull();
        assertThat(refused.code()).isEqualTo(code);
    }

    private void assertNothingPersisted(UUID reference) {
        assertThat(jdbc.sql("select count(*) from ledger.journal_entry where reference_id = ?").param(reference)
                .query(Integer.class).single()).isZero();
    }

    private BigDecimal projectedBalance(UUID account) {
        return jdbc.sql("select balance from ledger.ledger_balance where ledger_account_id = ?").param(account)
                .query(BigDecimal.class).single();
    }

    private BigDecimal sumOfPostings(UUID account) {
        return jdbc.sql("select coalesce(sum(amount), 0) from ledger.posting where ledger_account_id = ?")
                .param(account).query(BigDecimal.class).single();
    }

    private Map<UUID, Money> postings(UUID entry) {
        return jdbc.sql("select ledger_account_id, amount, currency from ledger.posting where journal_entry_id = ?")
                .param(entry).query((row, n) -> Map.entry(row.getObject(1, UUID.class),
                        Money.of(row.getString(2), row.getString(3))))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private LedgerEntryPosted published(UUID entryId) {
        List<LedgerEntryPosted> found = events.stream(LedgerEntryPosted.class)
                .filter(event -> event.entryId().equals(entryId)).toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }
}
