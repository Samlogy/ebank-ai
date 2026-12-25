CREATE TABLE customers.customer (
    id            UUID         NOT NULL PRIMARY KEY,
    keycloak_id   VARCHAR(255) NOT NULL UNIQUE,
    username      VARCHAR(255),
    email         VARCHAR(255),
    first_name    VARCHAR(255),
    last_name     VARCHAR(255),
    phone         VARCHAR(16),
    address_line1 VARCHAR(120),
    address_line2 VARCHAR(120),
    postal_code   VARCHAR(12),
    city          VARCHAR(80),
    country       CHAR(2),
    status        VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    kyc_status    VARCHAR(20)  NOT NULL CHECK (kyc_status IN ('NOT_STARTED', 'PENDING', 'VERIFIED', 'REJECTED')),
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    version       BIGINT       NOT NULL
);
