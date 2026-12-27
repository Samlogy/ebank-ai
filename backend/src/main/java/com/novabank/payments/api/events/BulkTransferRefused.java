package com.novabank.payments.api.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Demande, ou prévisualisation, refusée avant la création d'un lot. Un lot teste jusqu'à 50 IBAN à la fois :
 * {@code unknownBeneficiaries} révèle quelqu'un qui cherche des IBAN valides.
 *
 * @param code raison du refus, ex. {@code INVALID_LINES}
 */
public record BulkTransferRefused(UUID customerId, String code, int unknownBeneficiaries, Instant occurredAt) {
}
