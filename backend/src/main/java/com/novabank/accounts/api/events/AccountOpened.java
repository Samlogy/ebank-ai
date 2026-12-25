package com.novabank.accounts.api.events;

import java.time.Instant;
import java.util.UUID;

/** @param type {@code CHECKING} ou {@code SAVINGS} */
public record AccountOpened(UUID accountId, UUID customerId, String type, Instant occurredAt) {
}
