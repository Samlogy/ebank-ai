package com.novabank.customers.api.events;

import java.time.Instant;
import java.util.UUID;

public record CustomerRegistered(UUID customerId, Instant occurredAt) {
}
