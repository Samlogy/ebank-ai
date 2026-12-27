package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** L'argent a bougé, pour toutes les lignes. {@code customerId} est le client débité. */
public record BulkTransferExecuted(UUID bulkTransferId, UUID customerId, UUID sourceLedgerAccountId, Money total,
        List<Line> lines, Instant occurredAt) {

    public record Line(UUID targetLedgerAccountId, Money amount) {
    }
}
