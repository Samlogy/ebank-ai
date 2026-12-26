package com.novabank.accounts.domain;

import java.security.SecureRandom;
import java.util.Objects;
import java.util.regex.Pattern;

/** IBAN français valide (ISO 13616), sans espaces. */
public record Iban(String value) {

    private static final Pattern FRENCH = Pattern.compile("FR\\d{2}\\d{10}[0-9A-Z]{11}\\d{2}");
    private static final long MAX_ACCOUNT_NUMBER = 99_999_999_999L;
    private static final int VISIBLE = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    public Iban {
        Objects.requireNonNull(value, "value");
        if (!FRENCH.matcher(value).matches() || mod97(value.substring(4) + value.substring(0, 4)) != 1) {
            // Sans la valeur refusée : elle finirait dans les journaux.
            throw new IllegalArgumentException("IBAN invalide");
        }
    }

    /**
     * Numéro de compte tiré au hasard. S'ils se suivaient, les 4 caractères laissés visibles par {@link #masked()}
     * suffiraient à retrouver l'IBAN complet, et l'historique montre l'IBAN masqué à l'autre partie d'un virement.
     * Un doublon, très improbable, est refusé par la contrainte d'unicité en base.
     */
    public static Iban random(String bankCode, String branchCode) {
        return french(bankCode, branchCode, RANDOM.nextLong(1, MAX_ACCOUNT_NUMBER + 1));
    }

    /** Calcule la clé RIB puis la clé IBAN (ISO 7064 mod 97-10). */
    public static Iban french(String bankCode, String branchCode, long accountNumber) {
        if (accountNumber < 1 || accountNumber > MAX_ACCOUNT_NUMBER) {
            throw new IllegalArgumentException("Numéro de compte hors limites");
        }
        String account = bankCode + branchCode + "%011d".formatted(accountNumber);
        String bban = account + "%02d".formatted(97 - mod97(account + "00"));
        return new Iban("FR%02d".formatted(98 - mod97(bban + "FR00")) + bban);
    }

    /** Pays, clé et 4 derniers caractères : {@code FR76 **** **** **** **** ***0 189}. */
    public String masked() {
        String hidden = value.substring(0, VISIBLE) + "*".repeat(value.length() - 2 * VISIBLE)
                + value.substring(value.length() - VISIBLE);
        return hidden.replaceAll(".{4}(?=.)", "$0 ");
    }

    @Override
    public String toString() {
        return masked();
    }

    /** Reste de la division par 97, une lettre valant deux chiffres (A = 10 … Z = 35). */
    private static int mod97(String characters) {
        int remainder = 0;
        for (char character : characters.toCharArray()) {
            int digit = Character.digit(character, Character.MAX_RADIX);
            remainder = (remainder * (digit > 9 ? 100 : 10) + digit) % 97;
        }
        return remainder;
    }
}
