package com.novabank.audit.application;

import com.novabank.audit.domain.ActorType;
import com.novabank.audit.domain.AuditEvent;
import com.novabank.audit.domain.AuditTrail;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Enregistre un événement tel quel : les événements des modules ne contiennent pas de donnée personnelle. */
@Component
class AuditRecorder {

    private final AuditTrail trail;
    private final JsonMapper json;

    AuditRecorder(AuditTrail trail, JsonMapper json) {
        this.trail = trail;
        this.json = json;
    }

    void byCustomer(UUID customerId, Object event, Instant occurredAt) {
        trail.append(new AuditEvent(UUID.randomUUID(), event.getClass().getSimpleName(), customerId,
                ActorType.HUMAN, json.writeValueAsString(event), occurredAt));
    }
}
