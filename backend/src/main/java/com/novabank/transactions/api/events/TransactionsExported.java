package com.novabank.transactions.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Un client a demandé un export CSV. Sans le texte cherché, qui peut être une donnée personnelle.
 *
 * @param accountId {@code null} pour tous les comptes
 * @param from      début de la période, ou {@code null}
 * @param before    fin exclue, ou {@code null}
 */
public record TransactionsExported(UUID customerId, UUID accountId, Instant from, Instant before, Instant occurredAt) {
}
