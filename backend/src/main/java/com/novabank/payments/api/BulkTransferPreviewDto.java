package com.novabank.payments.api;

import com.novabank.payments.domain.BulkTransferCheck;
import com.novabank.shared.api.MoneyDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/**
 * @param total    somme des montants valides
 * @param fees     toujours 0
 * @param warnings à signaler au client, sans bloquer l'envoi
 * @param errors   à corriger avant l'envoi
 */
@Schema(name = "BulkTransferPreview")
record BulkTransferPreviewDto(MoneyDto total, MoneyDto fees, List<BulkTransferFindingDto> warnings,
        List<BulkTransferFindingDto> errors) {

    static BulkTransferPreviewDto from(BulkTransferCheck check) {
        String currency = check.total().currency().getCurrencyCode();
        return new BulkTransferPreviewDto(MoneyDto.from(check.total()),
                new MoneyDto(BigDecimal.ZERO.setScale(2).toPlainString(), currency),
                BulkTransferFindingDto.from(check.warnings()), BulkTransferFindingDto.from(check.errors()));
    }
}
