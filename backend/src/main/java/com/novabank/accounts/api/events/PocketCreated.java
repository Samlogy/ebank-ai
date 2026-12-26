package com.novabank.accounts.api.events;

import java.time.Instant;
import java.util.UUID;

/** Pocket créée ; son nom, choisi par le client, n'est pas publié. */
public record PocketCreated(UUID pocketId, UUID accountId, UUID customerId, Instant occurredAt) {
}
