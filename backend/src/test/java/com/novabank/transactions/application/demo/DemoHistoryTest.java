package com.novabank.transactions.application.demo;

import static java.util.stream.Collectors.counting;
import static java.util.stream.Collectors.groupingBy;
import static org.assertj.core.api.Assertions.assertThat;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.transactions.application.demo.DemoOperation.Party;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class DemoHistoryTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Instant UNTIL = Instant.parse("2026-12-20T12:00:00Z");

    private final List<DemoOperation> history = DemoHistory.until(UNTIL);

    @ParameterizedTest
    @EnumSource(value = Party.class, names = {"ALICE", "BOB"})
    void AC7_shouldGiveEachCustomerAYearOfRegularLife(Party customer) {
        assertThat(of(JournalEntryType.SALARY).filter(operation -> operation.to() == customer)).hasSize(12);
        assertThat(history.stream().filter(operation -> operation.from() == customer)
                .filter(operation -> operation.label().startsWith("PRLV LOYER"))).hasSize(12);
        assertThat(of(JournalEntryType.POCKET_MOVE).filter(operation -> operation.from() == customer))
                .hasSizeGreaterThanOrEqualTo(12);
        assertThat(of(JournalEntryType.TRANSFER).filter(operation -> operation.from() == customer)
                .filter(operation -> operation.to() == Party.ALICE || operation.to() == Party.BOB)).isNotEmpty();

        Map<YearMonth, Long> cards = of(JournalEntryType.CARD_PAYMENT)
                .filter(operation -> operation.from() == customer).collect(groupingBy(DemoHistoryTest::month, counting()));
        // Le premier et le dernier mois sont incomplets.
        for (YearMonth month = YearMonth.of(2026, 1); month.isBefore(YearMonth.of(2026, 12)); month = month.plusMonths(1)) {
            assertThat(cards.get(month)).as(month.toString()).isBetween(55L, 65L);
        }
    }

    @Test
    void AC7_shouldVisitAboutFortyMerchants() {
        assertThat(of(JournalEntryType.CARD_PAYMENT)
                .map(operation -> operation.metadata().get(NewJournalEntry.MERCHANT)).distinct().count())
                .isBetween(35L, 45L);
    }

    @Test
    void AC7_shouldStayWithinTheTwelveMonthsInOrder() {
        assertThat(history).isSortedAccordingTo(Comparator.comparing(DemoOperation::at));
        assertThat(history.getFirst().at()).isEqualTo(Instant.parse("2025-12-20T12:00:00Z"));
        assertThat(history.getLast().at()).isBeforeOrEqualTo(UNTIL);
    }

    @Test
    void shouldGiveTheSameMonthWhateverTheDay() {
        assertThat(DemoHistory.until(UNTIL)).isEqualTo(history);
        List<DemoOperation> later = DemoHistory.until(Instant.parse("2027-02-03T08:00:00Z"));
        assertThat(in(later, YearMonth.of(2026, 6))).isNotEmpty().isEqualTo(in(history, YearMonth.of(2026, 6)));
        assertThat(in(history, YearMonth.of(2026, 7))).isNotEqualTo(in(history, YearMonth.of(2026, 6)));
    }

    /** Les evals citent ces données : si ce test échoue, tous les mois ont changé, et leurs réponses attendues aussi. */
    @Test
    void shouldKeepTheReferenceMonth() {
        List<DemoOperation> june = in(history, YearMonth.of(2026, 6));
        assertThat(june).hasSize(130);
        assertThat(june.stream().map(operation -> operation.amount().amount()).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("10003.10");
        assertThat(june.stream().limit(3).map(operation -> operation.at() + " " + operation.label() + " "
                + operation.amount().amount())).containsExactly(
                        "2026-06-01T06:10:00Z CB AMAZON PAYMENTS LUXEMBOURG 22.14",
                        "2026-06-01T10:02:00Z CB BOULANGERIE MOULIN PARIS 5.58",
                        "2026-06-01T10:20:00Z CB BIG FERNAND PARIS 9 15.66");
    }

    /** Le ledger refuserait un solde négatif, et le backend ne démarrerait pas ce jour-là. */
    @Test
    void shouldNeverOverdrawWhateverTheDay() {
        for (LocalDate day = LocalDate.of(2026, 12, 1); day.isBefore(LocalDate.of(2029, 1, 1)); day = day.plusDays(1)) {
            Map<Party, BigDecimal> balances = new EnumMap<>(Party.class);
            for (DemoOperation operation : DemoHistory.until(day.atTime(12, 0).atZone(PARIS).toInstant())) {
                assertThat(operation.amount().amount()).isPositive();
                balances.merge(operation.to(), operation.amount().amount(), BigDecimal::add);
                BigDecimal left = balances.merge(operation.from(), operation.amount().amount().negate(), BigDecimal::add);
                if (!operation.from().name().startsWith("BANK_")) {
                    assertThat(left).as("%s, historique créé le %s", operation.from(), day).isNotNegative();
                }
            }
            // De quoi essayer les virements de l'application.
            assertThat(balances.get(Party.ALICE)).as("Alice, %s", day).isGreaterThan(new BigDecimal("600"));
            assertThat(balances.get(Party.BOB)).as("Bob, %s", day).isGreaterThan(new BigDecimal("600"));
        }
    }

    private Stream<DemoOperation> of(JournalEntryType type) {
        return history.stream().filter(operation -> operation.type() == type);
    }

    private static List<DemoOperation> in(List<DemoOperation> operations, YearMonth month) {
        return operations.stream().filter(operation -> month(operation).equals(month)).toList();
    }

    private static YearMonth month(DemoOperation operation) {
        return YearMonth.from(operation.at().atZone(PARIS));
    }
}
