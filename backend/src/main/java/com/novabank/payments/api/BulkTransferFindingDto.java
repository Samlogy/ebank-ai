package com.novabank.payments.api;

import com.novabank.payments.domain.BulkTransferCheck;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** @param field champ concerné ; les lignes comptent à partir de 0 */
@Schema(name = "BulkTransferFinding")
record BulkTransferFindingDto(@Schema(example = "lines[3].iban") String field,
        @Schema(example = "BENEFICIARY_NOT_FOUND") String code, String message) {

    static List<BulkTransferFindingDto> from(List<BulkTransferCheck.Finding> findings) {
        return findings.stream()
                .map(finding -> new BulkTransferFindingDto(finding.field(), finding.code(), finding.message())).toList();
    }
}
