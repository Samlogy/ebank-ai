package com.novabank.audit.application;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Le ledger ne connaît pas l'auteur : il est tracé par le module d'origine, retrouvé par la référence. */
@Component
class LedgerAuditListener {

    private final AuditRecorder recorder;

    LedgerAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    /**
     * {@code recordedAt} : une écriture peut être antidatée, l'audit garde le moment où elle a vraiment été passée.
     * Sans {@code description} ni {@code metadata}, qui peuvent contenir des données personnelles.
     */
    @ApplicationModuleListener
    void on(LedgerEntryPosted event) {
        recorder.bySystem("LedgerEntryPosted", new AuditedEntry(event.entryId(), event.type(), event.reversalOf(),
                event.referenceType(), event.referenceId(), event.postings(), Instant.now()), event.occurredAt());
    }

    private record AuditedEntry(UUID entryId, JournalEntryType type, UUID reversalOf, String referenceType,
            UUID referenceId, List<PostingLine> postings, Instant recordedAt) {
    }
}
