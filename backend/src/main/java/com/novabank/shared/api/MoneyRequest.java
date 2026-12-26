package com.novabank.shared.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Montant reçu d'un client : strictement positif, 2 décimales au maximum, en euros. */
@Schema(name = "MoneyInput")
public record MoneyRequest(
        @Schema(example = "1250.00")
        @NotNull
        @Pattern(regexp = "^(?!0+(\\.0+)?$)\\d{1,13}(\\.\\d{1,2})?$",
                message = "montant positif attendu, avec 2 décimales au maximum")
        String amount,
        @Schema(example = "EUR")
        @NotNull
        @Pattern(regexp = "^EUR$", message = "seul l'euro (EUR) est accepté")
        String currency) {

    /** À appeler après validation. */
    public Money toMoney() {
        return Money.of(amount, currency);
    }
}
