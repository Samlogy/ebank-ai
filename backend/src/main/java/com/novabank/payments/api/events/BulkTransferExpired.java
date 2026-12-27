package com.novabank.payments.api.events;

import java.time.Instant;
import java.util.UUID;

/** Le code OTP n'a pas été saisi à temps. */
public record BulkTransferExpired(UUID bulkTransferId, UUID customerId, Instant occurredAt) {
}
