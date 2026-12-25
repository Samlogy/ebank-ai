package com.novabank.accounts.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Compte d'un client. Le solde n'est pas ici : il appartient au ledger. */
@Entity
@Table(schema = "accounts", name = "account")
public class Account {

    public static final Currency EUR = Currency.getInstance("EUR");

    private static final String BIC = "NOVAFRPPXXX";

    @Id
    private UUID id;
    private UUID customerId;
    @Enumerated(EnumType.STRING)
    private AccountType type;
    private String label;
    private String iban;
    private String bic;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;
    @Enumerated(EnumType.STRING)
    private AccountStatus status;
    private UUID ledgerAccountId;
    private Instant openedAt;
    /** Objet et non primitif : {@code null} indique à Spring Data que le compte est nouveau. */
    @Version
    private Long version;

    protected Account() {
    }

    public static Account open(UUID id, UUID customerId, AccountType type, Iban iban, UUID ledgerAccountId) {
        Account account = new Account();
        account.id = id;
        account.customerId = customerId;
        account.type = type;
        account.label = type.defaultLabel();
        account.iban = iban.value();
        account.bic = BIC;
        account.currency = EUR.getCurrencyCode();
        account.status = AccountStatus.ACTIVE;
        account.ledgerAccountId = ledgerAccountId;
        account.openedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return account;
    }

    public void rename(String newLabel) {
        label = newLabel.strip();
    }

    public UUID id() {
        return id;
    }

    public UUID customerId() {
        return customerId;
    }

    public AccountType type() {
        return type;
    }

    public String label() {
        return label;
    }

    public Iban iban() {
        return new Iban(iban);
    }

    public String bic() {
        return bic;
    }

    public String currency() {
        return currency;
    }

    public AccountStatus status() {
        return status;
    }

    public UUID ledgerAccountId() {
        return ledgerAccountId;
    }

    public Instant openedAt() {
        return openedAt;
    }

    @Override
    public String toString() {
        return "Account[id=%s, type=%s, status=%s]".formatted(id, type, status);
    }
}
