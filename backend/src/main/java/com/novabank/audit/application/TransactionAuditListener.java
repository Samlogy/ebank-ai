package com.novabank.audit.application;

import com.novabank.transactions.api.events.TransactionsExported;
import com.novabank.transactions.api.events.TransactionsRebuilt;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class TransactionAuditListener {

    private final AuditRecorder recorder;

    TransactionAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @ApplicationModuleListener
    void on(TransactionsExported event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(TransactionsRebuilt event) {
        recorder.byEmployee(event, event.occurredAt());
    }
}
