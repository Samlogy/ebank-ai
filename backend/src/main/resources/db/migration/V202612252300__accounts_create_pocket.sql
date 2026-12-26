CREATE TABLE accounts.pocket (
    id                UUID          NOT NULL PRIMARY KEY,
    account_id        UUID          NOT NULL REFERENCES accounts.account (id),
    name              VARCHAR(40)   NOT NULL,
    goal_amount       NUMERIC(19,4) CHECK (goal_amount > 0),
    goal_currency     CHAR(3),
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('ACTIVE', 'CLOSED')),
    ledger_account_id UUID          NOT NULL UNIQUE,
    created_at        TIMESTAMPTZ   NOT NULL,
    version           BIGINT        NOT NULL,
    CHECK ((goal_amount IS NULL) = (goal_currency IS NULL))
);

CREATE INDEX pocket_by_account_idx ON accounts.pocket (account_id);
CREATE UNIQUE INDEX pocket_active_name_idx ON accounts.pocket (account_id, name) WHERE status = 'ACTIVE';
