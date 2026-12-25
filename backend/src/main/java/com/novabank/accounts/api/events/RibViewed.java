package com.novabank.accounts.api.events;

import java.time.Instant;
import java.util.UUID;

/** L'IBAN complet a été affiché au client. */
public record RibViewed(UUID accountId, UUID customerId, Instant occurredAt) {
}
