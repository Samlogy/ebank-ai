package com.novabank.transactions.api;

import com.novabank.shared.api.Printable;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.TransactionFilter;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * Filtres, tous facultatifs et cumulés.
 *
 * @param to dernier jour, inclus
 * @param q  texte cherché dans le libellé et la contrepartie
 */
record TransactionQuery(UUID accountId, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, Direction direction,
        @Pattern(regexp = AMOUNT, message = AMOUNT_MESSAGE) String minAmount,
        @Pattern(regexp = AMOUNT, message = AMOUNT_MESSAGE) String maxAmount,
        @Size(max = 50) @Printable String category, @Size(max = 100) @Printable String q) {

    private static final String AMOUNT = "|\\d{1,15}(\\.\\d{1,2})?";
    private static final String AMOUNT_MESSAGE = "montant positif attendu, avec 2 décimales au maximum";

    TransactionFilter toFilter() {
        return TransactionFilter.of(accountId, from, to, direction, amount(minAmount), amount(maxAmount),
                text(category), text(q));
    }

    private static BigDecimal amount(String value) {
        return text(value) == null ? null : new BigDecimal(value);
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
