-- Projection du ledger, reconstructible : ce n'est pas la source de vérité.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE TABLE transactions.transaction_view (
    id                       UUID          NOT NULL PRIMARY KEY,
    customer_id              UUID          NOT NULL,
    account_id               UUID          NOT NULL,
    pocket_id                UUID,
    ledger_entry_id          UUID          NOT NULL,
    ledger_account_id        UUID          NOT NULL,
    direction                VARCHAR(3)    NOT NULL CHECK (direction IN ('IN', 'OUT')),
    amount                   NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency                 CHAR(3)       NOT NULL,
    label                    VARCHAR(300)  NOT NULL,
    -- NULL : la banque elle-même.
    counterparty_name        VARCHAR(255),
    counterparty_iban_masked VARCHAR(40),
    type                     VARCHAR(20)   NOT NULL,
    category                 VARCHAR(50),
    category_source          VARCHAR(10)   CHECK (category_source IN ('RULE', 'AI', 'USER')),
    merchant                 VARCHAR(255),
    booked_at                TIMESTAMPTZ   NOT NULL,
    reference_type           VARCHAR(40)   NOT NULL,
    reference_id             UUID          NOT NULL,
    search_vector            TSVECTOR      GENERATED ALWAYS AS
        (to_tsvector('french', label || ' ' || coalesce(counterparty_name, ''))) STORED,
    -- Stocké en minuscules : ILIKE sur le texte recomposé prenait 200 ms pour 100 000 lignes, contre 85 ms.
    search_text              TEXT          GENERATED ALWAYS AS
        (lower(label || ' ' || coalesce(counterparty_name, ''))) STORED,
    -- Un événement rejoué retombe sur la même ligne.
    UNIQUE (ledger_entry_id, ledger_account_id)
);

CREATE INDEX transaction_by_customer_idx ON transactions.transaction_view (customer_id, booked_at DESC, id DESC);
CREATE INDEX transaction_by_account_idx
    ON transactions.transaction_view (customer_id, account_id, booked_at DESC, id DESC);
CREATE INDEX transaction_by_category_idx ON transactions.transaction_view (customer_id, category, booked_at);
CREATE INDEX transaction_search_idx ON transactions.transaction_view USING gin (search_vector);
-- Pour un morceau de mot (« carref »), que la recherche en français ne trouve pas.
CREATE INDEX transaction_trigram_idx ON transactions.transaction_view
    USING gin (search_text gin_trgm_ops);
