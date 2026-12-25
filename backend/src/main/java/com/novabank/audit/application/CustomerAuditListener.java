package com.novabank.audit.application;

import com.novabank.audit.domain.ActorType;
import com.novabank.audit.domain.AuditEvent;
import com.novabank.audit.domain.AuditTrail;
import com.novabank.customers.api.events.CustomerProfileUpdated;
import com.novabank.customers.api.events.CustomerRegistered;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Le client est l'acteur : lui seul crée ou modifie son profil. */
@Component
class CustomerAuditListener {

    private final AuditTrail trail;
    private final JsonMapper json;

    CustomerAuditListener(AuditTrail trail, JsonMapper json) {
        this.trail = trail;
        this.json = json;
    }

    @ApplicationModuleListener
    void on(CustomerRegistered event) {
        append(event, event.customerId(), event.occurredAt());
    }

    @ApplicationModuleListener
    void on(CustomerProfileUpdated event) {
        append(event, event.customerId(), event.occurredAt());
    }

    private void append(Object event, UUID customerId, Instant occurredAt) {
        trail.append(new AuditEvent(UUID.randomUUID(), event.getClass().getSimpleName(), customerId,
                ActorType.HUMAN, json.writeValueAsString(event), occurredAt));
    }
}
