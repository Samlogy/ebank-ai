package com.novabank.transactions.domain;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/** Position dans la liste, juste après une transaction. Opaque pour le client. */
public record Cursor(Instant bookedAt, UUID id) {

    /** Une date plus lointaine, donc forgée, ferait échouer PostgreSQL. */
    private static final Instant LATEST = Instant.parse("9999-12-31T00:00:00Z");

    public static Cursor after(Transaction transaction) {
        return new Cursor(transaction.bookedAt(), transaction.id());
    }

    public String encode() {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((bookedAt + "|" + id).getBytes(StandardCharsets.UTF_8));
    }

    public static Cursor decode(String encoded) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8).split("\\|", 2);
            Instant bookedAt = Instant.parse(parts[0]);
            if (bookedAt.isBefore(Instant.EPOCH) || bookedAt.isAfter(LATEST)) {
                throw TransactionException.invalidCursor();
            }
            return new Cursor(bookedAt, UUID.fromString(parts[1]));
        } catch (IllegalArgumentException | DateTimeException | ArrayIndexOutOfBoundsException invalid) {
            throw TransactionException.invalidCursor();
        }
    }
}
