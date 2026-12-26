CREATE TABLE payments.transfer (
    id                       UUID          NOT NULL PRIMARY KEY,
    customer_id              UUID          NOT NULL,
    kind                     VARCHAR(20)   NOT NULL CHECK (kind IN ('TRANSFER', 'POCKET_MOVE')),
    source_ledger_account_id UUID          NOT NULL,
    target_ledger_account_id UUID          NOT NULL,
    -- Affiché au client avant sa confirmation : libellé de son compte, ou IBAN masqué.
    target_name              VARCHAR(60)   NOT NULL,
    amount                   NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency                 CHAR(3)       NOT NULL,
    label                    VARCHAR(140),
    status                   VARCHAR(30)   NOT NULL,
    rejection_code           VARCHAR(50),
    journal_entry_id         UUID          UNIQUE,
    created_at               TIMESTAMPTZ   NOT NULL,
    executed_at              TIMESTAMPTZ,
    version                  BIGINT        NOT NULL,
    CHECK (source_ledger_account_id <> target_ledger_account_id),
    CHECK ((status = 'EXECUTED') = (journal_entry_id IS NOT NULL)),
    CHECK ((status = 'EXECUTED') = (executed_at IS NOT NULL)),
    CHECK ((status = 'REJECTED') = (rejection_code IS NOT NULL))
);

-- Plafond journalier.
CREATE INDEX transfer_executed_idx ON payments.transfer (customer_id, executed_at) WHERE status = 'EXECUTED';
-- Expiration des demandes d'OTP.
CREATE INDEX transfer_pending_sca_idx ON payments.transfer (created_at) WHERE status = 'PENDING_SCA';

CREATE TABLE payments.idempotency_key (
    customer_id     UUID        NOT NULL,
    key             UUID        NOT NULL,
    request_hash    CHAR(64)    NOT NULL,
    response_status SMALLINT    NOT NULL,
    response_body   JSONB       NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_id, key)
);

CREATE INDEX idempotency_key_created_idx ON payments.idempotency_key (created_at);
