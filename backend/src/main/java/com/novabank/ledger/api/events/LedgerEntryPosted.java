package com.novabank.ledger.api.events;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.PostingLine;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Publié pour chaque écriture, extournes comprises.
 * {@code description} et {@code metadata} peuvent contenir des données personnelles : ne pas les journaliser.
 */
public record LedgerEntryPosted(UUID entryId, JournalEntryType type, String referenceType, UUID referenceId,
        String description, List<PostingLine> postings, Map<String, String> metadata, Instant occurredAt) {
}
