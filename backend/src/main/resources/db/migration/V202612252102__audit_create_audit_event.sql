CREATE TABLE audit.audit_event (
    id          UUID         NOT NULL PRIMARY KEY,
    type        VARCHAR(100) NOT NULL,
    actor_id    UUID,
    actor_type  VARCHAR(10)  NOT NULL CHECK (actor_type IN ('HUMAN', 'AI', 'SYSTEM')),
    payload     JSONB        NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL
);

CREATE INDEX audit_event_by_actor_idx ON audit.audit_event (actor_id, occurred_at);

-- Insertion seulement : la base refuse toute modification, même par erreur de code.
CREATE FUNCTION audit.refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only';
END;
$$;

CREATE TRIGGER audit_event_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON audit.audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION audit.refuse_change();
