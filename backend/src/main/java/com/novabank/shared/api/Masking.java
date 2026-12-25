package com.novabank.shared.api;

/** Masque les données personnelles avant de les écrire dans un log (CLAUDE.md §4.7). */
public final class Masking {

    private static final String HIDDEN = "***";
    private static final int VISIBLE_DIGITS = 2;
    private static final int MIN_PHONE_LENGTH = 10;

    private Masking() {
    }

    /** {@code alice@example.test} devient {@code a***@example.test}. */
    public static String email(String email) {
        if (email == null) {
            return null;
        }
        int at = email.indexOf('@');
        if (at < 1) {
            return HIDDEN;
        }
        // Une seule lettre avant l'arobase : la montrer révélerait toute l'adresse.
        return (at == 1 ? "" : email.substring(0, 1)) + HIDDEN + email.substring(at);
    }

    /** {@code +33612345678} devient {@code *** 78}. */
    public static String phone(String phone) {
        if (phone == null) {
            return null;
        }
        return phone.length() < MIN_PHONE_LENGTH ? HIDDEN
                : HIDDEN + " " + phone.substring(phone.length() - VISIBLE_DIGITS);
    }
}
