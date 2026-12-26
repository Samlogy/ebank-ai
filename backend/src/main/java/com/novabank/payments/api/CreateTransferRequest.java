package com.novabank.payments.api;

import com.novabank.payments.application.TransferOrder;
import com.novabank.shared.api.MoneyRequest;
import com.novabank.shared.api.Printable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** @param sourcePocketId pocket du compte source à débiter, à la place du compte */
record CreateTransferRequest(@NotNull UUID sourceAccountId, UUID sourcePocketId, @NotNull @Valid TransferTarget target,
        @NotNull @Valid MoneyRequest amount, @Size(max = 140) @Printable String label) {

    TransferOrder toOrder() {
        String stripped = label == null || label.isBlank() ? null : label.strip();
        return new TransferOrder(sourceAccountId, sourcePocketId, target.toOrder(), amount.toMoney(), stripped);
    }
}
