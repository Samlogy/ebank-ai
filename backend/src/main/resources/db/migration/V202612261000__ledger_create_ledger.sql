CREATE TABLE ledger.ledger_account (
    id         UUID        NOT NULL PRIMARY KEY,
    owner_type VARCHAR(20) NOT NULL CHECK (owner_type IN ('CUSTOMER_ACCOUNT', 'POCKET', 'BANK_INTERNAL')),
    owner_id   UUID        NOT NULL,
    currency   CHAR(3)     NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (owner_type, owner_id, currency)
);

CREATE TABLE ledger.journal_entry (
    id             UUID        NOT NULL PRIMARY KEY,
    type           VARCHAR(20) NOT NULL,
    reference_type VARCHAR(40) NOT NULL,
    reference_id   UUID        NOT NULL,
    description    VARCHAR(255),
    -- UNIQUE : une écriture ne s'extourne qu'une fois, même avec deux demandes simultanées.
    reversal_of    UUID        UNIQUE REFERENCES ledger.journal_entry (id),
    occurred_at    TIMESTAMPTZ NOT NULL,
    CHECK ((type = 'REVERSAL') = (reversal_of IS NOT NULL))
);

CREATE INDEX journal_entry_by_reference_idx ON ledger.journal_entry (reference_type, reference_id);

CREATE TABLE ledger.posting (
    id                UUID          NOT NULL PRIMARY KEY,
    journal_entry_id  UUID          NOT NULL REFERENCES ledger.journal_entry (id),
    ledger_account_id UUID          NOT NULL REFERENCES ledger.ledger_account (id),
    -- 2 décimales, comme Money : un montant plus précis fausserait le solde affiché.
    amount            NUMERIC(19,4) NOT NULL CHECK (amount <> 0 AND amount = round(amount, 2)),
    currency          CHAR(3)       NOT NULL
);

CREATE INDEX posting_by_entry_idx ON ledger.posting (journal_entry_id);
CREATE INDEX posting_by_account_idx ON ledger.posting (ledger_account_id);

-- Projection : seule table qui accepte un UPDATE, dans la transaction de l'écriture.
CREATE TABLE ledger.ledger_balance (
    ledger_account_id UUID          NOT NULL PRIMARY KEY REFERENCES ledger.ledger_account (id),
    balance           NUMERIC(19,4) NOT NULL,
    version           BIGINT        NOT NULL
);

-- Un trigger et non un REVOKE : le REVOKE est sans effet sur un superutilisateur (cas du poste local),
-- et pour un propriétaire ordinaire il bloque aussi le contrôle de la clé étrangère de posting.
CREATE FUNCTION ledger.refuse_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% refused on ledger.%', TG_OP, TG_TABLE_NAME;
END;
$$;

CREATE TRIGGER ledger_account_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger.ledger_account
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_change();

CREATE TRIGGER ledger_balance_never_deleted
    BEFORE DELETE OR TRUNCATE ON ledger.ledger_balance
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_change();

CREATE TRIGGER journal_entry_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger.journal_entry
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_change();

CREATE TRIGGER posting_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON ledger.posting
    FOR EACH STATEMENT EXECUTE FUNCTION ledger.refuse_change();
