package com.novabank.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.shared.api.CurrencyMismatchException;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalEntryTest {

    private static final Currency EUR = Currency.getInstance("EUR");

    private final LedgerAccount customer = LedgerAccount.open(OwnerType.CUSTOMER_ACCOUNT, UUID.randomUUID(), EUR);
    private final LedgerAccount pocket = LedgerAccount.open(OwnerType.POCKET, UUID.randomUUID(), EUR);
    private final LedgerAccount bank = LedgerAccount.open(OwnerType.BANK_INTERNAL, UUID.randomUUID(), EUR);

    @Test
    void AC1_shouldRequireTwoNonZeroMovementsThatAddUpToZero() {
        assertNotBalanced();
        assertNotBalanced(move(customer, "10"));
        assertNotBalanced(move(customer, "-10"), move(bank, "9.99"));
        assertNotBalanced(move(customer, "0"), move(bank, "0"));
        assertNotBalanced(move(customer, "-10"), move(bank, "10"), move(pocket, "0"));
        assertNotBalanced(move(customer, "-10"), new Movement(bank.id(), Money.of("10", "USD")));
    }

    @Test
    void AC4_shouldReverseEveryMovementAndKeepTheReference() {
        JournalEntry entry = entry(move(bank, "-30"), move(customer, "10"), move(pocket, "20"));

        JournalEntry reversal = entry.reverse();

        assertThat(reversal.movements())
                .containsExactly(move(bank, "30"), move(customer, "-10"), move(pocket, "-20"));
        assertThat(reversal.reversalOf()).isEqualTo(entry.id()).isNotEqualTo(reversal.id());
        assertThat(reversal.type()).isEqualTo("REVERSAL");
        assertThat(reversal.referenceId()).isEqualTo(entry.referenceId());
        assertThat(entry.reversalOf()).isNull();
    }

    @Test
    void AC4_shouldNotReverseAReversal() {
        JournalEntry reversal = entry(move(bank, "-30"), move(customer, "30")).reverse();
        assertThatThrownBy(reversal::reverse).isInstanceOfSatisfying(LedgerException.class,
                refused -> assertThat(refused.code()).isEqualTo("ENTRY_NOT_REVERSIBLE"));
    }

    @Test
    void shouldReserveTheReversalType() {
        assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.of("REVERSAL", "TRANSFER",
                UUID.randomUUID(), null, List.of(move(bank, "-1"), move(customer, "1"))));
    }

    @Test
    void shouldAcceptAPastDateButNotAFutureOne() {
        List<Movement> movements = List.of(move(bank, "-1"), move(customer, "1"));
        Instant past = Instant.parse("2026-01-15T10:30:00.123456789Z");
        assertThat(JournalEntry.of("OTHER", "TEST", UUID.randomUUID(), null, movements, past).occurredAt())
                .isEqualTo(Instant.parse("2026-01-15T10:30:00.123456Z"));

        assertThatIllegalArgumentException().isThrownBy(() -> JournalEntry.of("OTHER", "TEST", UUID.randomUUID(), null,
                movements, Instant.now().plusSeconds(60)));
    }

    @Test
    void shouldDateAnEntryAndItsReversalOfNow() {
        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);
        JournalEntry old = JournalEntry.of("OTHER", "TEST", UUID.randomUUID(), null,
                List.of(move(bank, "-1"), move(customer, "1")), Instant.parse("2026-01-15T10:30:00Z"));
        assertThat(entry(move(bank, "-1"), move(customer, "1")).occurredAt()).isBetween(before, Instant.now());
        // L'annulation d'une opération ancienne a lieu aujourd'hui.
        assertThat(old.reverse().occurredAt()).isBetween(before, Instant.now());
    }

    @Test
    void shouldApplyTheNetAmountOfAnEntry() {
        LedgerBalance balance = LedgerBalance.zero(customer);
        balance.apply(entry(move(customer, "-5"), move(customer, "15"), move(bank, "-10")));
        assertThat(balance.amount()).isEqualTo(Money.of("10", "EUR"));
    }

    @Test
    void shouldLetOnlyTheBankGoBelowZero() {
        LedgerBalance bankBalance = LedgerBalance.zero(bank);
        bankBalance.apply(entry(move(bank, "-10"), move(customer, "10")));
        assertThat(bankBalance.amount()).isEqualTo(Money.of("-10", "EUR"));

        for (LedgerAccount account : List.of(customer, pocket)) {
            LedgerBalance balance = LedgerBalance.zero(account);
            assertThatThrownBy(() -> balance.apply(entry(move(account, "-0.01"), move(bank, "0.01"))))
                    .isInstanceOfSatisfying(LedgerException.class,
                            refused -> assertThat(refused.code()).isEqualTo("INSUFFICIENT_FUNDS"));
            assertThat(balance.amount()).isEqualTo(Money.of("0", "EUR"));
        }
    }

    @Test
    void shouldRefuseAnotherCurrencyThanTheAccount() {
        LedgerBalance balance = LedgerBalance.zero(customer);
        JournalEntry dollars = entry(new Movement(bank.id(), Money.of("-1", "USD")),
                new Movement(customer.id(), Money.of("1", "USD")));
        assertThatThrownBy(() -> balance.apply(dollars)).isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    void ownerTypesShouldMatchTheApi() {
        assertThat(Arrays.stream(OwnerType.values()).map(Enum::name))
                .containsExactlyElementsOf(Arrays.stream(LedgerOwnerType.values()).map(Enum::name).toList());
    }

    private static void assertNotBalanced(Movement... movements) {
        assertThatThrownBy(() -> entry(movements)).isInstanceOfSatisfying(LedgerException.class,
                refused -> assertThat(refused.code()).isEqualTo("ENTRY_NOT_BALANCED"));
    }

    private static JournalEntry entry(Movement... movements) {
        return JournalEntry.of("TRANSFER", "TRANSFER", UUID.randomUUID(), null, List.of(movements));
    }

    private static Movement move(LedgerAccount account, String amount) {
        return new Movement(account.id(), Money.of(amount, "EUR"));
    }
}
