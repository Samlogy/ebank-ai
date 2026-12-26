package com.novabank.transactions.api.events;

import com.novabank.shared.api.Money;
import java.util.UUID;

/**
 * Un client a un nouveau mouvement. Peut être publié deux fois pour le même {@code transactionId}.
 * {@code label} et {@code counterpartyName} sont des données personnelles : ne pas les journaliser.
 *
 * @param counterpartyName {@code null} pour la banque
 * @param amount           toujours positif
 * @param direction        {@code IN} ou {@code OUT}
 */
public record TransactionRecorded(UUID transactionId, UUID customerId, String label, String counterpartyName,
        String type, Money amount, String direction) {

    @Override
    public String toString() {
        return "TransactionRecorded[transactionId=%s, type=%s]".formatted(transactionId, type);
    }
}
