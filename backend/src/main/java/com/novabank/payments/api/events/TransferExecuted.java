package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** L'argent a bougé. {@code customerId} est le client débité. */
public record TransferExecuted(UUID transferId, UUID customerId, UUID sourceLedgerAccountId,
        UUID targetLedgerAccountId, Money amount, Instant occurredAt) {
}
