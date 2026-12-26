package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** Le virement attend un code OTP. */
public record TransferPendingSca(UUID transferId, UUID customerId, Money amount, Instant occurredAt) {
}
