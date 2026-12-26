package com.novabank.ledger.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Ligne d'une écriture, telle qu'enregistrée. */
@Entity
@Immutable
@Table(schema = "ledger", name = "posting")
class Posting {

    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journal_entry_id")
    private JournalEntry entry;
    private UUID ledgerAccountId;
    @Column(precision = 19, scale = 4)
    private BigDecimal amount;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;

    protected Posting() {
    }

    Posting(JournalEntry entry, Movement movement) {
        this.id = UUID.randomUUID();
        this.entry = entry;
        this.ledgerAccountId = movement.ledgerAccountId();
        this.amount = movement.amount().amount();
        this.currency = movement.amount().currency().getCurrencyCode();
    }

    Movement movement() {
        return new Movement(ledgerAccountId, new Money(amount, Currency.getInstance(currency)));
    }
}
