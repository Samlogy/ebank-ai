package com.novabank.payments.api;

import com.novabank.payments.application.BulkTransferOrder;
import com.novabank.payments.domain.BulkTransfer;
import com.novabank.payments.domain.RequestedLine;
import com.novabank.shared.api.Printable;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

record CreateBulkTransferRequest(@NotNull UUID sourceAccountId, @Size(max = 140) @Printable String label,
        @NotNull @Size(min = BulkTransfer.MIN_LINES, max = BulkTransfer.MAX_LINES) List<@NotNull @Valid Line> lines) {

    @Schema(name = "BulkTransferLineInput")
    record Line(@NotNull @Size(max = 50) String iban, @NotNull @Valid Amount amount,
            @Size(max = 140) @Printable String label) {

        @Override
        public String toString() {
            return "Line[***]";
        }
    }

    /** Un montant invalide n'est pas un 400 : il figure dans les erreurs de sa ligne, avec toutes les autres. */
    @Schema(name = "BulkTransferAmountInput")
    record Amount(@Schema(example = "1250.00") @NotNull @Size(max = 30) String amount,
            @Schema(example = "EUR") @NotNull
            @Pattern(regexp = "^EUR$", message = "seul l'euro (EUR) est accepté") String currency) {
    }

    BulkTransferOrder toOrder() {
        String stripped = label == null || label.isBlank() ? null : label.strip();
        return new BulkTransferOrder(sourceAccountId, stripped, lines.stream()
                .map(line -> new RequestedLine(line.iban(), line.amount().amount(), line.label())).toList());
    }
}
