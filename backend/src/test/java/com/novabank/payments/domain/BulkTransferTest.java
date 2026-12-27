package com.novabank.payments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.novabank.shared.api.Money;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BulkTransferTest {

    private static final BigDecimal THRESHOLD = new BigDecimal("500");

    @Test
    void AC1_shouldExecuteEveryLineWithTheBulk() {
        BulkTransfer transfer = bulk(3, "10");
        assertThat(transfer.total()).isEqualTo(Money.of("30", "EUR"));
        transfer.execute(UUID.randomUUID());
        assertThat(transfer.executedAt()).isNotNull();
        assertThat(transfer.lines()).extracting(BulkTransferLine::lineNo).containsExactly(1, 2, 3);
        assertThat(transfer.lines()).allMatch(line -> line.status() == TransferStatus.EXECUTED
                && line.errorCode() == null);
    }

    @Test
    void AC2_shouldNeverExistWithAnInvalidLine() {
        BulkTransferCheck check = new BulkTransferCheck(Money.of("20", "EUR"), lines(2, "10"),
                List.of(new BulkTransferCheck.Finding("lines[2].iban", "BENEFICIARY_NOT_FOUND", "Inconnu")), List.of());
        assertThatThrownBy(() -> BulkTransfer.create(UUID.randomUUID(), UUID.randomUUID(), null, check))
                .isInstanceOfSatisfying(BulkTransferException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("INVALID_LINES");
                    assertThat(refused.errors()).isEqualTo(check.errors());
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 51})
    void AC1_shouldRefuseTooFewOrTooManyLines(int count) {
        assertThatIllegalArgumentException().isThrownBy(() -> bulk(count, "1"));
    }

    @ParameterizedTest
    @CsvSource({"2, 250, false", "2, 250.01, true", "10, 1, false", "11, 1, true"})
    void AC4_shouldNeedAnOtpAboveTheAmountOrTenLines(int count, String amount, boolean expected) {
        assertThat(bulk(count, amount).needsStrongAuthentication(THRESHOLD)).isEqualTo(expected);
    }

    @Test
    void AC4_shouldBlameOnlyTheLinesThatFailed() {
        BulkTransfer transfer = bulk(3, "10");
        transfer.awaitStrongAuthentication();
        assertThat(transfer.isPending()).isTrue();
        transfer.reject("BENEFICIARY_NOT_FOUND", List.of(transfer.lines().get(1).targetLedgerAccountId()));
        assertThat(transfer.rejectionCode()).isEqualTo("BENEFICIARY_NOT_FOUND");
        assertThat(transfer.lines()).allMatch(line -> line.status() == TransferStatus.REJECTED);
        assertThat(transfer.lines()).extracting(BulkTransferLine::errorCode)
                .containsExactly(null, "BENEFICIARY_NOT_FOUND", null);
    }

    @Test
    void shouldNeverLeaveAFinalStatus() {
        List<Consumer<BulkTransfer>> actions = List.of(BulkTransfer::awaitStrongAuthentication,
                transfer -> transfer.execute(UUID.randomUUID()), transfer -> transfer.reject("CODE"),
                BulkTransfer::expire);
        for (Consumer<BulkTransfer> ending : actions.subList(1, 4)) {
            for (Consumer<BulkTransfer> next : actions) {
                BulkTransfer transfer = bulk(2, "1");
                transfer.awaitStrongAuthentication();
                ending.accept(transfer);
                TransferStatus last = transfer.status();
                assertThatIllegalStateException().isThrownBy(() -> next.accept(transfer));
                assertThat(transfer.lines()).allMatch(line -> line.status() == last);
            }
        }
    }

    private static BulkTransfer bulk(int count, String amount) {
        Money total = lines(count, amount).stream().map(BulkTransferCheck.Line::amount)
                .reduce(Money.of("0", "EUR"), Money::add);
        return BulkTransfer.create(UUID.randomUUID(), UUID.randomUUID(), "Voyage",
                new BulkTransferCheck(total, lines(count, amount), List.of(), List.of()));
    }

    private static List<BulkTransferCheck.Line> lines(int count, String amount) {
        return IntStream.range(0, count).mapToObj(i -> new BulkTransferCheck.Line(UUID.randomUUID(), "FR76 ***",
                Money.of(amount, "EUR"), null)).toList();
    }
}
