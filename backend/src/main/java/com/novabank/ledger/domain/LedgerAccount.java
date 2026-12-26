package com.novabank.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Compte du ledger. Son solde est dans {@link LedgerBalance}. */
@Entity
@Immutable
@Table(schema = "ledger", name = "ledger_account")
public class LedgerAccount {

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    private OwnerType ownerType;
    private UUID ownerId;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;
    private Instant createdAt;

    protected LedgerAccount() {
    }

    public static LedgerAccount open(OwnerType ownerType, UUID ownerId, Currency currency) {
        LedgerAccount account = new LedgerAccount();
        account.id = UUID.randomUUID();
        account.ownerType = ownerType;
        account.ownerId = ownerId;
        account.currency = currency.getCurrencyCode();
        account.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return account;
    }

    public UUID id() {
        return id;
    }

    public Currency currency() {
        return Currency.getInstance(currency);
    }

    boolean canBeNegative() {
        return ownerType == OwnerType.BANK_INTERNAL;
    }
}
