package com.novabank.payments.domain;

import com.novabank.shared.api.Money;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Ligne d'un virement groupé telle que le client l'a saisie : le montant peut être invalide.
 *
 * @param iban  les espaces et les minuscules sont acceptés, comme sur un RIB copié
 * @param label libellé, ou {@code null}
 */
public record RequestedLine(String iban, String amount, String label) {

    private static final Pattern POSITIVE = Pattern.compile("^(?!0+(\\.0+)?$)\\d{1,13}(\\.\\d+)?$");
    private static final Pattern TWO_DECIMALS = Pattern.compile("^\\d+(\\.\\d{1,2})?$");

    public RequestedLine {
        iban = iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        label = label == null || label.isBlank() ? null : label.strip();
    }

    /** @return le montant en euros, ou vide s'il est invalide. Jamais d'arrondi */
    public Optional<Money> money() {
        return isPositive() && hasTwoDecimalsAtMost() ? Optional.of(Money.of(amount, "EUR")) : Optional.empty();
    }

    boolean isPositive() {
        return POSITIVE.matcher(amount).matches();
    }

    boolean hasTwoDecimalsAtMost() {
        return TWO_DECIMALS.matcher(amount).matches();
    }

    /** Sans l'IBAN ni le libellé : ils finiraient dans les journaux. */
    @Override
    public String toString() {
        return "RequestedLine[***]";
    }
}
