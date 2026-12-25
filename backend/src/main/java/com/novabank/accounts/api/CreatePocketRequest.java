package com.novabank.accounts.api;

import com.novabank.shared.api.MoneyRequest;
import com.novabank.shared.api.Printable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param goalAmount objectif facultatif */
record CreatePocketRequest(
        @NotBlank @Size(max = 40) @Printable String name,
        @Valid MoneyRequest goalAmount) {
}
