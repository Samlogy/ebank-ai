package com.novabank.audit.domain;

import java.time.Instant;
import java.util.UUID;

/** @param payload JSON, sans donnée personnelle */
public record AuditEvent(UUID id, String type, UUID actorId, ActorType actorType, String payload,
        Instant occurredAt) {
}
