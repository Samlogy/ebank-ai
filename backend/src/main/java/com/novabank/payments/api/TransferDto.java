package com.novabank.payments.api;

import com.novabank.payments.application.TransferView;
import com.novabank.shared.api.MoneyDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * @param targetName    libellé du compte ou de la pocket du client, ou IBAN masqué
 * @param rejectionCode raison d'un virement {@code REJECTED}, ex. {@code INSUFFICIENT_FUNDS}
 */
@Schema(name = "Transfer")
record TransferDto(UUID id,
        @Schema(allowableValues = {"PENDING_SCA", "EXECUTED", "REJECTED", "EXPIRED"}) String status,
        String targetName, MoneyDto amount, String label, String rejectionCode, Instant createdAt, Instant executedAt) {

    static TransferDto from(TransferView view) {
        return new TransferDto(view.id(), view.status().name(), view.targetName(), MoneyDto.from(view.amount()),
                view.label(), view.rejectionCode(), view.createdAt(), view.executedAt());
    }
}
