package com.novabank.audit.domain;

/** Journal en insertion seule. */
public interface AuditTrail {

    void append(AuditEvent event);
}
