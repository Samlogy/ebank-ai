package com.novabank.payments.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.novabank.shared.api.Money;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TransferOrderTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final Money TEN = Money.of("10", "EUR");
    private static final TransferOrder.Target IBAN = new TransferOrder.Iban("FR7630006000011234567890189");

    @Test
    void AC6_shouldGiveEveryDifferentOrderItsOwnFingerprint() {
        List<String> fingerprints = Stream.of(
                new TransferOrder(A, null, IBAN, TEN, null),
                new TransferOrder(B, null, IBAN, TEN, null),
                new TransferOrder(A, B, IBAN, TEN, null),
                new TransferOrder(A, null, new TransferOrder.OwnAccount(B), TEN, null),
                new TransferOrder(A, null, new TransferOrder.OwnPocket(B), TEN, null),
                new TransferOrder(A, null, IBAN, Money.of("10.01", "EUR"), null),
                new TransferOrder(A, null, IBAN, TEN, "-"),
                new TransferOrder(A, null, IBAN, TEN, "Loyer")).map(TransferOrder::fingerprint).toList();
        assertThat(fingerprints).doesNotHaveDuplicates().allMatch(value -> value.length() == 64);
    }

    @Test
    void AC6_shouldRecogniseTheSameOrder() {
        assertThat(new TransferOrder(A, null, IBAN, Money.of("10.00", "EUR"), "Loyer").fingerprint())
                .isEqualTo(new TransferOrder(A, null, IBAN, TEN, "Loyer").fingerprint());
    }

    @Test
    void shouldNotPrintTheIbanNorTheLabel() {
        assertThat(new TransferOrder(A, null, IBAN, TEN, "Loyer").toString() + IBAN)
                .doesNotContain("FR76", "Loyer");
    }
}
