package com.novabank.accounts.api.events;

import java.time.Instant;
import java.util.UUID;

/** Pocket clôturée, donc vide. */
public record PocketClosed(UUID pocketId, UUID accountId, UUID customerId, Instant occurredAt) {
}
