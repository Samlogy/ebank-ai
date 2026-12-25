-- Registre des événements Spring Modulith (structure v2 fournie par spring-modulith-events-jdbc).
-- Ne contient que les événements pas encore traités par leur listener.
CREATE SCHEMA IF NOT EXISTS shared;

CREATE TABLE shared.event_publication (
    id                     UUID        NOT NULL PRIMARY KEY,
    listener_id            TEXT        NOT NULL,
    event_type             TEXT        NOT NULL,
    serialized_event       TEXT        NOT NULL,
    publication_date       TIMESTAMPTZ NOT NULL,
    completion_date        TIMESTAMPTZ,
    status                 TEXT,
    completion_attempts    INT,
    last_resubmission_date TIMESTAMPTZ
);

CREATE INDEX event_publication_serialized_event_hash_idx ON shared.event_publication USING hash (serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON shared.event_publication (completion_date);
