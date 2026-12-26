package com.novabank.transactions.api.events;

import java.time.Instant;

/** @param requestedBy identifiant Keycloak de l'administrateur */
public record TransactionsRebuilt(String requestedBy, Instant occurredAt) {
}
