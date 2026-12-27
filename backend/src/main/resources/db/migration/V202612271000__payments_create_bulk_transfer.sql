CREATE TABLE payments.bulk_transfer (
    id                       UUID          NOT NULL PRIMARY KEY,
    customer_id              UUID          NOT NULL,
    source_ledger_account_id UUID          NOT NULL,
    total_amount             NUMERIC(19,4) NOT NULL CHECK (total_amount > 0),
    currency                 CHAR(3)       NOT NULL,
    label                    VARCHAR(140),
    status                   VARCHAR(30)   NOT NULL,
    rejection_code           VARCHAR(50),
    line_count               INTEGER       NOT NULL CHECK (line_count BETWEEN 2 AND 50),
    -- Tout ou rien : une seule écriture pour le lot (ADR-0005).
    journal_entry_id         UUID          UNIQUE,
    created_at               TIMESTAMPTZ   NOT NULL,
    executed_at              TIMESTAMPTZ,
    version                  BIGINT        NOT NULL,
    CHECK ((status = 'EXECUTED') = (journal_entry_id IS NOT NULL)),
    CHECK ((status = 'EXECUTED') = (executed_at IS NOT NULL)),
    CHECK ((status = 'REJECTED') = (rejection_code IS NOT NULL))
);

-- Plafond journalier.
CREATE INDEX bulk_transfer_executed_idx ON payments.bulk_transfer (customer_id, executed_at) WHERE status = 'EXECUTED';
-- Expiration des demandes d'OTP.
CREATE INDEX bulk_transfer_pending_sca_idx ON payments.bulk_transfer (created_at) WHERE status = 'PENDING_SCA';

CREATE TABLE payments.bulk_transfer_line (
    id                       UUID          NOT NULL PRIMARY KEY,
    bulk_transfer_id         UUID          NOT NULL REFERENCES payments.bulk_transfer (id),
    -- À partir de 1, dans l'ordre de la demande.
    line_no                  INTEGER       NOT NULL CHECK (line_no BETWEEN 1 AND 50),
    target_ledger_account_id UUID          NOT NULL,
    iban_masked              VARCHAR(60)   NOT NULL,
    amount                   NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    label                    VARCHAR(140),
    status                   VARCHAR(30)   NOT NULL,
    -- Seulement sur la ligne qui a fait refuser le lot.
    error_code               VARCHAR(50),
    UNIQUE (bulk_transfer_id, line_no),
    CHECK (error_code IS NULL OR status = 'REJECTED')
);
