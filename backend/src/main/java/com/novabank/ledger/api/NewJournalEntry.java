package com.novabank.ledger.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Écriture à passer.
 *
 * @param referenceType objet à l'origine de l'écriture, ex. {@code TRANSFER}
 * @param description   libellé, ou {@code null}
 * @param metadata      informations transmises dans l'événement seulement, ex. {@link #MERCHANT}
 * @param occurredAt    date de l'opération, jamais future ; {@code null} pour maintenant. Une date passée est réservée
 *                      à la reprise d'un historique : une opération réelle a lieu quand elle est passée
 */
public record NewJournalEntry(JournalEntryType type, String referenceType, UUID referenceId, String description,
        List<PostingLine> postings, Map<String, String> metadata, Instant occurredAt) {

    /** {@code referenceType} d'un virement groupé : un débit du total, et un crédit par ligne. */
    public static final String BULK_TRANSFER = "BULK_TRANSFER";

    /** Commerçant d'un paiement par carte. */
    public static final String MERCHANT = "merchant";

    /** Autre contrepartie extérieure à la banque, ex. un employeur. */
    public static final String COUNTERPARTY = "counterparty";

    public NewJournalEntry {
        postings = List.copyOf(postings);
        metadata = Map.copyOf(metadata);
    }

    /** Écriture à la date du moment. */
    public NewJournalEntry(JournalEntryType type, String referenceType, UUID referenceId, String description,
            List<PostingLine> postings, Map<String, String> metadata) {
        this(type, referenceType, referenceId, description, postings, metadata, null);
    }

    /** Sans libellé ni métadonnées, qui peuvent contenir des données personnelles. */
    @Override
    public String toString() {
        return "NewJournalEntry[type=%s, reference=%s:%s]".formatted(type, referenceType, referenceId);
    }
}
