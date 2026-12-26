package com.novabank.transactions.domain;

import com.novabank.shared.api.Money;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.UUID;

/**
 * Mouvement d'un compte ou d'une pocket, tel que son propriétaire le voit.
 *
 * @param accountId        compte, ou compte qui contient la pocket
 * @param amount           toujours positif, le sens est dans {@code direction}
 * @param counterpartyName {@code null} pour la banque elle-même
 */
public record Transaction(UUID id, UUID customerId, UUID accountId, UUID pocketId, UUID ledgerEntryId,
        UUID ledgerAccountId, Direction direction, Money amount, String label, String counterpartyName,
        String counterpartyIbanMasked, TransactionType type, String category, String merchant, Instant bookedAt,
        String referenceType, UUID referenceId) {

    /** Toujours le même pour un même mouvement : un lien reste valable après une reconstruction. */
    public static UUID idOf(UUID ledgerEntryId, UUID ledgerAccountId) {
        return UUID.nameUUIDFromBytes(ByteBuffer.allocate(32)
                .putLong(ledgerEntryId.getMostSignificantBits()).putLong(ledgerEntryId.getLeastSignificantBits())
                .putLong(ledgerAccountId.getMostSignificantBits()).putLong(ledgerAccountId.getLeastSignificantBits())
                .array());
    }

    /** Sans libellé, contrepartie ni montant. */
    @Override
    public String toString() {
        return "Transaction[id=%s]".formatted(id);
    }
}
