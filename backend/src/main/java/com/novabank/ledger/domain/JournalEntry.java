package com.novabank.ledger.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.annotations.Immutable;

/** Écriture comptable équilibrée. Elle ne change jamais : on l'annule en passant l'écriture inverse. */
@Entity
@Immutable
@Table(schema = "ledger", name = "journal_entry")
public class JournalEntry {

    public static final String REVERSAL = "REVERSAL";

    @Id
    private UUID id;
    private String type;
    private String referenceType;
    private UUID referenceId;
    private String description;
    private UUID reversalOf;
    private Instant occurredAt;
    /** {@code mappedBy} : sinon Hibernate relierait les postings par un UPDATE, que la base refuse. */
    @OneToMany(mappedBy = "entry", cascade = CascadeType.PERSIST)
    private List<Posting> postings;

    protected JournalEntry() {
    }

    /** @param description libellé, ou {@code null} */
    public static JournalEntry of(String type, String referenceType, UUID referenceId, String description,
            Collection<Movement> movements) {
        if (REVERSAL.equals(type)) {
            throw new IllegalArgumentException("Une extourne passe par reverse()");
        }
        return create(type, referenceType, referenceId, description, null, movements);
    }

    /** Écriture inverse, liée à celle-ci. */
    public JournalEntry reverse() {
        if (reversalOf != null) {
            throw LedgerException.notReversible();
        }
        return create(REVERSAL, referenceType, referenceId, description, id, movements().stream()
                .map(movement -> new Movement(movement.ledgerAccountId(), movement.amount().negate())).toList());
    }

    private static JournalEntry create(String type, String referenceType, UUID referenceId, String description,
            UUID reversalOf, Collection<Movement> movements) {
        requireBalanced(movements);
        JournalEntry entry = new JournalEntry();
        entry.id = UUID.randomUUID();
        entry.type = type;
        entry.referenceType = referenceType;
        entry.referenceId = referenceId;
        entry.description = description;
        entry.reversalOf = reversalOf;
        entry.occurredAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        entry.postings = movements.stream().map(movement -> new Posting(entry, movement)).toList();
        return entry;
    }

    private static void requireBalanced(Collection<Movement> movements) {
        Map<Currency, BigDecimal> sums = new HashMap<>();
        for (Movement movement : movements) {
            Money amount = movement.amount();
            if (amount.amount().signum() == 0) {
                throw LedgerException.notBalanced();
            }
            sums.merge(amount.currency(), amount.amount(), BigDecimal::add);
        }
        if (movements.size() < 2 || sums.values().stream().anyMatch(sum -> sum.signum() != 0)) {
            throw LedgerException.notBalanced();
        }
    }

    public List<Movement> movements() {
        return postings.stream().map(Posting::movement).toList();
    }

    public Set<UUID> ledgerAccountIds() {
        return movements().stream().map(Movement::ledgerAccountId).collect(Collectors.toSet());
    }

    public UUID id() {
        return id;
    }

    public String type() {
        return type;
    }

    public String referenceType() {
        return referenceType;
    }

    public UUID referenceId() {
        return referenceId;
    }

    /** @return le libellé, ou {@code null} */
    public String description() {
        return description;
    }

    /** @return l'écriture annulée par celle-ci, ou {@code null} */
    public UUID reversalOf() {
        return reversalOf;
    }

    public Instant occurredAt() {
        return occurredAt;
    }
}
