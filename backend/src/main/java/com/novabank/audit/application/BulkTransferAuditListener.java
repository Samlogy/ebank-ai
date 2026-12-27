package com.novabank.audit.application;

import com.novabank.payments.api.events.BulkTransferExecuted;
import com.novabank.payments.api.events.BulkTransferExpired;
import com.novabank.payments.api.events.BulkTransferPendingSca;
import com.novabank.payments.api.events.BulkTransferRefused;
import com.novabank.payments.api.events.BulkTransferRejected;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
class BulkTransferAuditListener {

    private final AuditRecorder recorder;

    BulkTransferAuditListener(AuditRecorder recorder) {
        this.recorder = recorder;
    }

    @ApplicationModuleListener
    void on(BulkTransferExecuted event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(BulkTransferExpired event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(BulkTransferPendingSca event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(BulkTransferRefused event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }

    @ApplicationModuleListener
    void on(BulkTransferRejected event) {
        recorder.byCustomer(event.customerId(), event, event.occurredAt());
    }
}
