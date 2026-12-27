package com.novabank.payments.api;

import com.novabank.payments.application.BulkTransferView;
import com.novabank.shared.api.MoneyDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** @param rejectionCode raison d'un lot {@code REJECTED}, ex. {@code INSUFFICIENT_FUNDS} */
@Schema(name = "BulkTransfer")
record BulkTransferDto(UUID id,
        @Schema(allowableValues = {"PENDING_SCA", "EXECUTED", "REJECTED", "EXPIRED"}) String status,
        MoneyDto total, String label, String rejectionCode, Instant createdAt, Instant executedAt, List<Line> lines) {

    /**
     * @param lineNo    à partir de 1, dans l'ordre de la demande
     * @param status    celui du lot : tout ou rien
     * @param errorCode seulement sur une ligne qui a fait refuser le lot à la confirmation
     */
    @Schema(name = "BulkTransferLine")
    record Line(int lineNo, String ibanMasked, MoneyDto amount, String label, String status, String errorCode) {
    }

    static BulkTransferDto from(BulkTransferView view) {
        return new BulkTransferDto(view.id(), view.status().name(), MoneyDto.from(view.total()), view.label(),
                view.rejectionCode(), view.createdAt(), view.executedAt(), view.lines().stream()
                        .map(line -> new Line(line.lineNo(), line.ibanMasked(), MoneyDto.from(line.amount()),
                                line.label(), line.status().name(), line.errorCode())).toList());
    }
}
