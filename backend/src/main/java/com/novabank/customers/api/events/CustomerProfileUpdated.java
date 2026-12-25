package com.novabank.customers.api.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** @param changedFields noms des champs modifiés, jamais leurs valeurs */
public record CustomerProfileUpdated(UUID customerId, List<String> changedFields, Instant occurredAt) {
}
