package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** Le lot attend un code OTP. */
public record BulkTransferPendingSca(UUID bulkTransferId, UUID customerId, Money total, int lineCount,
        Instant occurredAt) {
}
