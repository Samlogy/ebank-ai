package com.novabank.payments.application;

import com.novabank.payments.domain.TransferStatus;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** État d'un virement groupé au moment de la réponse. */
public record BulkTransferView(UUID id, TransferStatus status, Money total, String label, String rejectionCode,
        Instant createdAt, Instant executedAt, List<Line> lines) {

    public record Line(int lineNo, String ibanMasked, Money amount, String label, TransferStatus status,
            String errorCode) {
    }
}
