package com.novabank.audit.application;

import com.novabank.payments.api.events.TransferExecuted;
import com.novabank.payments.api.events.TransferExpired;
import com.novabank.payments.api.events.TransferPendingSca;
import com.novabank.payments.api.events.TransferRefused;
import com.novabank.payments.api.events.TransferRejected;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class TransferAuditListener {

    private final AuditRecorder recorder;

    TransferAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @ApplicationModuleListener
    void on(TransferExecuted event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(TransferRejected event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(TransferRefused event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(TransferExpired event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(TransferPendingSca event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }
}
