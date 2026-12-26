package com.novabank.ledger.infrastructure;

import com.novabank.ledger.domain.JournalEntry;
import com.novabank.ledger.domain.LedgerAccount;
import com.novabank.ledger.domain.LedgerBalance;
import com.novabank.ledger.domain.LedgerRepository;
import com.novabank.shared.api.Money;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/** {@code persist} et non {@code save} : Spring Data ferait un SELECT avant chaque insertion, faute de version. */
@Repository
class JpaLedgerRepository implements LedgerRepository {

    private final EntityManager entities;

    JpaLedgerRepository(EntityManager entities) {
        this.entities = entities;
    }

    @Override
    public void open(LedgerAccount account) {
        entities.persist(account);
        entities.persist(LedgerBalance.zero(account));
    }

    @Override
    public void append(JournalEntry entry) {
        entities.persist(entry);
    }

    @Override
    public Optional<JournalEntry> findEntry(UUID entryId) {
        return Optional.ofNullable(entities.find(JournalEntry.class, entryId));
    }

    @Override
    public boolean isReversed(UUID entryId) {
        return entities.createQuery("select count(e) from JournalEntry e where e.reversalOf = :id", Long.class)
                .setParameter("id", entryId).getSingleResult() > 0;
    }

    /** Lit des valeurs et non des entités : une entité déjà chargée resterait périmée au moment du verrou. */
    @Override
    public Map<UUID, Money> readBalances(Set<UUID> ledgerAccountIds) {
        if (ledgerAccountIds.isEmpty()) {
            return Map.of();
        }
        return entities.createQuery("""
                        select a.id, b.balance, a.currency from LedgerBalance b join b.account a
                        where a.id in :ids""", Object[].class)
                .setParameter("ids", ledgerAccountIds).getResultStream()
                .collect(Collectors.toMap(row -> (UUID) row[0],
                        row -> new Money((BigDecimal) row[1], Currency.getInstance((String) row[2]))));
    }

    @Override
    public List<LedgerBalance> lockBalances(Set<UUID> ledgerAccountIds) {
        // Charge les comptes en une requête, avant le verrou : LedgerBalance.account les lirait sinon un par un.
        entities.createQuery("select a from LedgerAccount a where a.id in :ids", LedgerAccount.class)
                .setParameter("ids", ledgerAccountIds).getResultList();
        return entities.createQuery("""
                        select b from LedgerBalance b where b.ledgerAccountId in :ids
                        order by b.ledgerAccountId""", LedgerBalance.class)
                .setParameter("ids", ledgerAccountIds)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }
}
