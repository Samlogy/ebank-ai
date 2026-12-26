package com.novabank.payments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.novabank.shared.api.Money;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class TransferTest {

    private static final UUID ENTRY = UUID.randomUUID();

    private static final List<Consumer<Transfer>> ACTIONS = List.of(Transfer::awaitStrongAuthentication,
            transfer -> transfer.execute(ENTRY), transfer -> transfer.reject("CODE"), Transfer::expire);

    @Test
    void shouldExecuteDirectlyOrAfterStrongAuthentication() {
        Transfer direct = transfer();
        direct.execute(ENTRY);
        assertThat(direct.status()).isEqualTo(TransferStatus.EXECUTED);
        assertThat(direct.executedAt()).isNotNull();

        Transfer confirmed = transfer();
        confirmed.awaitStrongAuthentication();
        assertThat(confirmed.isPending()).isTrue();
        assertThat(confirmed.executedAt()).isNull();
        confirmed.execute(ENTRY);
        assertThat(confirmed.status()).isEqualTo(TransferStatus.EXECUTED);
    }

    @Test
    void shouldNeverLeaveAFinalStatus() {
        for (Consumer<Transfer> ending : ACTIONS.subList(1, 4)) {
            for (Consumer<Transfer> next : ACTIONS) {
                Transfer transfer = transfer();
                transfer.awaitStrongAuthentication();
                ending.accept(transfer);
                assertThatIllegalStateException().isThrownBy(() -> next.accept(transfer));
            }
        }
    }

    @Test
    void shouldOnlyExpireWhileWaiting() {
        assertThatIllegalStateException().isThrownBy(() -> transfer().expire());
    }

    @Test
    void shouldRefuseTheSameAccountOnBothSides() {
        UUID account = UUID.randomUUID();
        assertThatThrownBy(() -> Transfer.create(UUID.randomUUID(), TransferKind.TRANSFER, account, account,
                "Compte courant", Money.of("1", "EUR"), null)).isInstanceOfSatisfying(TransferException.class,
                        refused -> assertThat(refused.code()).isEqualTo("SAME_ACCOUNT"));
    }

    @Test
    void shouldKnowItsAge() {
        assertThat(transfer().isOlderThan(Duration.ofMinutes(10))).isFalse();
        assertThat(transfer().isOlderThan(Duration.ofMinutes(-1))).isTrue();
    }

    private static Transfer transfer() {
        return Transfer.create(UUID.randomUUID(), TransferKind.TRANSFER, UUID.randomUUID(), UUID.randomUUID(),
                "Compte courant", Money.of("30", "EUR"), "Loyer");
    }
}
