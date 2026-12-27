package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** Aucune ligne n'est exécutée. {@code code} : raison du refus, ex. {@code INSUFFICIENT_FUNDS}. */
public record BulkTransferRejected(UUID bulkTransferId, UUID customerId, String code, Money total, int lineCount,
        Instant occurredAt) {
}
