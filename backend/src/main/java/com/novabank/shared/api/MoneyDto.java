package com.novabank.shared.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** @param amount chaîne, pour éviter les erreurs d'arrondi des nombres JavaScript */
@Schema(name = "Money")
public record MoneyDto(@Schema(example = "1250.00") String amount, @Schema(example = "EUR") String currency) {

    public static MoneyDto from(Money money) {
        return new MoneyDto(money.amount().toPlainString(), money.currency().getCurrencyCode());
    }
}
