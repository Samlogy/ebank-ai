package com.novabank.payments.application;

import com.novabank.payments.domain.Transfer;
import com.novabank.payments.domain.TransferStatus;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.UUID;

/** État d'un virement au moment de la réponse. Conservé en JSON pour l'idempotence. */
public record TransferView(UUID id, TransferStatus status, String targetName, Money amount, String label, String rejectionCode,
        Instant createdAt, Instant executedAt) {

    static TransferView from(Transfer transfer) {
        return new TransferView(transfer.id(), transfer.status(), transfer.targetName(), transfer.amount(),
                transfer.label(), transfer.rejectionCode(), transfer.createdAt(), transfer.executedAt());
    }
}
