package com.novabank.transactions.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.novabank.shared.api.Money;
import com.novabank.transactions.domain.Cursor;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionFilter;
import com.novabank.transactions.domain.TransactionRepository;
import com.novabank.transactions.domain.TransactionType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class TransactionServiceTest {

    private static final TransactionFilter ALL = TransactionFilter.of(null, null, null, null, null, null, null, null);

    /** Lignes déjà remises à chaque lecture de la base. */
    private final List<Integer> sentBeforeEachRead = new ArrayList<>();
    private int sent;

    @Test
    void AC6_shouldSendEachPageBeforeReadingTheNextOne() {
        export(2_500);
        assertThat(sentBeforeEachRead).containsExactly(0, 1_000, 2_000);
        assertThat(sent).isEqualTo(2_500);
    }

    @Test
    void AC6_shouldNotReadBeyondTenThousandLines() {
        export(50_000);
        assertThat(sentBeforeEachRead).hasSize(10);
        assertThat(sent).isEqualTo(10_000);
    }

    private void export(int total) {
        TransactionService service = new TransactionService(new Lines(total), event -> { },
                TransactionOperations.withoutTransaction());
        service.export(UUID.randomUUID(), ALL, row -> sent++);
    }

    private final class Lines implements TransactionRepository {

        private final int total;

        private Lines(int total) {
            this.total = total;
        }

        @Override
        public List<Transaction> search(UUID customerId, TransactionFilter filter, Cursor after, int limit) {
            assertThat(limit).isLessThanOrEqualTo(1_000);
            sentBeforeEachRead.add(sent);
            return IntStream.range(sent, Math.min(total, sent + limit)).mapToObj(n -> line()).toList();
        }

        @Override
        public void record(Transaction transaction) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void rebuild(Transaction transaction) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Transaction> find(UUID customerId, UUID id) {
            throw new UnsupportedOperationException();
        }

        private static Transaction line() {
            UUID id = UUID.randomUUID();
            return new Transaction(id, id, id, null, id, id, Direction.IN, Money.of("1", "EUR"), "Ligne", null, null,
                    TransactionType.OTHER, null, null, Instant.now(), "TEST", id);
        }
    }
}
