package com.novabank.accounts.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Sous-compte pour mettre de l'argent de côté. Le solde appartient au ledger. */
@Entity
@Table(schema = "accounts", name = "pocket")
public class Pocket {

    public static final int MAX_PER_ACCOUNT = 10;

    @Id
    private UUID id;
    private UUID accountId;
    private String name;
    @Column(precision = 19, scale = 4)
    private BigDecimal goalAmount;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String goalCurrency;
    @Enumerated(EnumType.STRING)
    private PocketStatus status;
    private UUID ledgerAccountId;
    private Instant createdAt;
    /** Objet et non primitif : {@code null} indique à Spring Data que la pocket est nouvelle. */
    @Version
    private Long version;

    protected Pocket() {
    }

    /** @param goal objectif, ou {@code null} */
    public static Pocket create(UUID id, UUID accountId, String name, Money goal, UUID ledgerAccountId) {
        Pocket pocket = new Pocket();
        pocket.id = id;
        pocket.accountId = accountId;
        pocket.status = PocketStatus.ACTIVE;
        pocket.ledgerAccountId = ledgerAccountId;
        pocket.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        pocket.update(name, goal);
        return pocket;
    }

    /** Un argument {@code null} laisse le champ inchangé. */
    public void update(String newName, Money newGoal) {
        if (!isActive()) {
            throw PocketException.closed();
        }
        if (newName != null) {
            name = newName;
        }
        if (newGoal != null) {
            goalAmount = newGoal.amount();
            goalCurrency = newGoal.currency().getCurrencyCode();
        }
    }

    public void close(Money balance) {
        if (balance.amount().signum() != 0) {
            throw PocketException.notEmpty();
        }
        status = PocketStatus.CLOSED;
    }

    public boolean isActive() {
        return status == PocketStatus.ACTIVE;
    }

    public UUID id() {
        return id;
    }

    public UUID accountId() {
        return accountId;
    }

    public String name() {
        return name;
    }

    /** @return l'objectif, ou {@code null} */
    public Money goal() {
        return goalAmount == null ? null : new Money(goalAmount, Currency.getInstance(goalCurrency));
    }

    public PocketStatus status() {
        return status;
    }

    public UUID ledgerAccountId() {
        return ledgerAccountId;
    }

    public Instant createdAt() {
        return createdAt;
    }

    @Override
    public String toString() {
        return "Pocket[id=%s, status=%s]".formatted(id, status);
    }
}
