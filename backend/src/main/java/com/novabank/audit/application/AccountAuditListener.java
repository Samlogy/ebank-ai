package com.novabank.audit.application;

import com.novabank.accounts.api.events.AccountOpened;
import com.novabank.accounts.api.events.PocketClosed;
import com.novabank.accounts.api.events.PocketCreated;
import com.novabank.accounts.api.events.RibViewed;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Le client est l'acteur, y compris pour le compte courant ouvert par son inscription. */
@Component
class AccountAuditListener {

    private final AuditRecorder recorder;

    AccountAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @ApplicationModuleListener
    void on(AccountOpened event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(PocketCreated event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(PocketClosed event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(RibViewed event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }
}
