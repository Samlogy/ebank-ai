package com.novabank.payments.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Réponses déjà données, pour répondre à l'identique si la demande est renvoyée. */
public interface IdempotencyStore {

    Optional<Response> find(UUID customerId, UUID key);

    void save(UUID customerId, UUID key, Response response);

    int deleteCreatedBefore(Instant limit);

    /** @param body JSON */
    record Response(String requestHash, int status, String body) {
    }
}
