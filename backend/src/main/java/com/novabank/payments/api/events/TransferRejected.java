package com.novabank.payments.api.events;

import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** @param code raison du refus, ex. {@code INSUFFICIENT_FUNDS} */
public record TransferRejected(UUID transferId, UUID customerId, String code, Money amount, Instant occurredAt) {
}
