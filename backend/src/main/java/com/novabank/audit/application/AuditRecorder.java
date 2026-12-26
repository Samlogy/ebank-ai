package com.novabank.audit.application;

import com.novabank.audit.domain.ActorType;
import com.novabank.audit.domain.AuditEvent;
import com.novabank.audit.domain.AuditTrail;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Le contenu enregistré ne doit pas contenir de donnée personnelle. */
@Component
class AuditRecorder {

    private final AuditTrail trail;
    private final JsonMapper json;

    AuditRecorder(AuditTrail trail, JsonMapper json) {
        this.trail = trail;
        this.json = json;
    }

    /** Enregistre l'événement tel quel. */
    void byCustomer(UUID customerId, Object event, Instant occurredAt) {
        trail.append(new AuditEvent(UUID.randomUUID(), event.getClass().getSimpleName(), customerId,
                ActorType.HUMAN, json.writeValueAsString(event), occurredAt));
    }

    /** Un employé n'a pas de profil client : son identifiant Keycloak est dans l'événement. */
    void byEmployee(Object event, Instant occurredAt) {
        byCustomer(null, event, occurredAt);
    }

    void bySystem(String type, Object payload, Instant occurredAt) {
        trail.append(new AuditEvent(UUID.randomUUID(), type, null, ActorType.SYSTEM,
                json.writeValueAsString(payload), occurredAt));
    }
}
