package com.novabank.audit.infrastructure;

import com.novabank.audit.domain.AuditEvent;
import com.novabank.audit.domain.AuditTrail;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAuditTrail implements AuditTrail {

    private final JdbcClient jdbc;

    JdbcAuditTrail(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(AuditEvent event) {
        jdbc.sql("""
                insert into audit.audit_event (id, type, actor_id, actor_type, payload, occurred_at)
                values (:id, :type, :actorId, :actorType, :payload::jsonb, :occurredAt)""")
                .param("id", event.id())
                .param("type", event.type())
                .param("actorId", event.actorId())
                .param("actorType", event.actorType().name())
                .param("payload", event.payload())
                .param("occurredAt", event.occurredAt().atOffset(ZoneOffset.UTC))
                .update();
    }
}
