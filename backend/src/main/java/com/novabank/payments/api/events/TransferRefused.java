package com.novabank.payments.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Demande refusée avant la création d'un virement. Une série de {@code BENEFICIARY_NOT_FOUND} peut révéler
 * quelqu'un qui cherche des IBAN valides.
 */
public record TransferRefused(UUID customerId, String code, Instant occurredAt) {
}
