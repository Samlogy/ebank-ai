package com.novabank.audit.application;

import com.novabank.ledger.api.events.LedgerEntryPosted;
import java.util.Map;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Le ledger ne connaît pas l'auteur : il est tracé par le module d'origine, retrouvé par la référence. */
@Component
class LedgerAuditListener {

    private final AuditRecorder recorder;

    LedgerAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    /** Sans {@code description} ni {@code metadata}, qui peuvent contenir des données personnelles. */
    @ApplicationModuleListener
    void on(LedgerEntryPosted event) {
        recorder.bySystem("LedgerEntryPosted", Map.of(
                "entryId", event.entryId(),
                "type", event.type(),
                "referenceType", event.referenceType(),
                "referenceId", event.referenceId(),
                "postings", event.postings()), event.occurredAt());
    }
}
