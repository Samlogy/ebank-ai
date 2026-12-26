package com.novabank.transactions.application;

import com.novabank.ledger.api.LedgerHistory;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.transactions.api.events.TransactionsRebuilt;
import com.novabank.transactions.domain.TransactionRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reconstruit la projection depuis le ledger. Ne supprime rien et ne publie pas {@code TransactionRecorded} :
 * les clients seraient notifiés une seconde fois. Peut être relancée, ou tourner pendant que des écritures arrivent.
 */
@Service
public class TransactionRebuild {

    private static final int PAGE = 500;

    private final LedgerHistory ledger;
    private final TransactionProjection projection;
    private final TransactionRepository transactions;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    TransactionRebuild(LedgerHistory ledger, TransactionProjection projection, TransactionRepository transactions,
            ApplicationEventPublisher events, TransactionTemplate transaction) {
        this.ledger = ledger;
        this.projection = projection;
        this.transactions = transactions;
        this.events = events;
        this.transaction = transaction;
    }

    /**
     * @param requestedBy identifiant Keycloak de l'administrateur, pour l'audit
     * @return nombre d'écritures relues
     */
    public int run(String requestedBy) {
        transaction.executeWithoutResult(
                status -> events.publishEvent(new TransactionsRebuilt(requestedBy, Instant.now())));
        int read = 0;
        UUID after = null;
        List<LedgerEntryPosted> page;
        do {
            page = ledger.entriesAfter(after, PAGE);
            List<LedgerEntryPosted> entries = page;
            // Une transaction par page, pour ne pas garder des verrous sur toute la table.
            transaction.executeWithoutResult(status -> projection.of(entries).forEach(transactions::rebuild));
            read += page.size();
            after = page.isEmpty() ? after : page.getLast().entryId();
        } while (page.size() == PAGE);
        return read;
    }
}
