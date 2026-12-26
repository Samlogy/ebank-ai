package com.novabank.ledger.api;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Écriture à passer.
 *
 * @param referenceType objet à l'origine de l'écriture, ex. {@code TRANSFER}
 * @param description   libellé, ou {@code null}
 * @param metadata      informations transmises dans l'événement seulement, ex. {@link #MERCHANT}
 */
public record NewJournalEntry(JournalEntryType type, String referenceType, UUID referenceId, String description,
        List<PostingLine> postings, Map<String, String> metadata) {

    /** Commerçant d'un paiement par carte. */
    public static final String MERCHANT = "merchant";

    /** Autre contrepartie extérieure à la banque, ex. un employeur. */
    public static final String COUNTERPARTY = "counterparty";

    public NewJournalEntry {
        postings = List.copyOf(postings);
        metadata = Map.copyOf(metadata);
    }

    /** Sans libellé ni métadonnées, qui peuvent contenir des données personnelles. */
    @Override
    public String toString() {
        return "NewJournalEntry[type=%s, reference=%s:%s]".formatted(type, referenceType, referenceId);
    }
}
