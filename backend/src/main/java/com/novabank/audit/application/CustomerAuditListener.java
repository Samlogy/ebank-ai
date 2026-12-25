package com.novabank.audit.application;

import com.novabank.customers.api.events.CustomerProfileUpdated;
import com.novabank.customers.api.events.CustomerRegistered;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/** Le client est l'acteur : lui seul crée ou modifie son profil. */
@Component
class CustomerAuditListener {

    private final AuditRecorder recorder;

    CustomerAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @ApplicationModuleListener
    void on(CustomerRegistered event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(CustomerProfileUpdated event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }
}
