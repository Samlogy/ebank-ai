-- 11 chiffres : longueur d'un numéro de compte français.
CREATE SEQUENCE accounts.account_number_seq MAXVALUE 99999999999;

CREATE TABLE accounts.account (
    id                UUID        NOT NULL PRIMARY KEY,
    customer_id       UUID        NOT NULL,
    type              VARCHAR(20) NOT NULL CHECK (type IN ('CHECKING', 'SAVINGS')),
    label             VARCHAR(60) NOT NULL,
    iban              VARCHAR(34) NOT NULL UNIQUE,
    bic               VARCHAR(11) NOT NULL,
    currency          CHAR(3)     NOT NULL,
    status            VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    ledger_account_id UUID        NOT NULL UNIQUE,
    opened_at         TIMESTAMPTZ NOT NULL,
    version           BIGINT      NOT NULL
);

CREATE INDEX account_by_customer_idx ON accounts.account (customer_id);
CREATE UNIQUE INDEX account_one_checking_per_customer_idx ON accounts.account (customer_id)
    WHERE type = 'CHECKING' AND status <> 'CLOSED';
