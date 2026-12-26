package com.novabank.transactions.application;

import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.transactions.api.events.TransactionRecorded;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionRepository;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class LedgerEntryListener {

    private final TransactionProjection projection;
    private final TransactionRepository transactions;
    private final ApplicationEventPublisher events;

    LedgerEntryListener(TransactionProjection projection, TransactionRepository transactions,
            ApplicationEventPublisher events) {
        this.projection = projection;
        this.transactions = transactions;
        this.events = events;
    }

    /** Peut être rejoué : les lignes sont reprises, et {@link TransactionRecorded} publié à nouveau. */
    @ApplicationModuleListener
    void on(LedgerEntryPosted entry) {
        for (Transaction transaction : projection.of(List.of(entry))) {
            transactions.record(transaction);
            events.publishEvent(new TransactionRecorded(transaction.id(), transaction.customerId(), transaction.label(),
                    transaction.counterpartyName(), transaction.type().name(), transaction.amount(),
                    transaction.direction().name()));
        }
    }
}
