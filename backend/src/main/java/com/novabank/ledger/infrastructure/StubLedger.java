package com.novabank.ledger.infrastructure;

import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.shared.api.Money;
import java.util.Currency;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Bouchon : ne stocke rien, tous les soldes valent 0 €. À supprimer quand SPEC-004 fournira le vrai ledger. */
@Component
class StubLedger implements LedgerQueries, LedgerCommands {

    private static final Money ZERO = Money.of("0", "EUR");

    @Override
    public Money balanceOf(UUID ledgerAccountId) {
        return ZERO;
    }

    @Override
    public Map<UUID, Money> balancesOf(Set<UUID> ledgerAccountIds) {
        return ledgerAccountIds.stream().collect(Collectors.toMap(Function.identity(), id -> ZERO));
    }

    @Override
    public UUID openLedgerAccount(LedgerOwnerType ownerType, UUID ownerId, Currency currency) {
        return UUID.randomUUID();
    }

    @Override
    public UUID post(NewJournalEntry entry) {
        throw new UnsupportedOperationException("SPEC-004 : ledger à implémenter");
    }

    @Override
    public UUID reverse(UUID entryId) {
        throw new UnsupportedOperationException("SPEC-004 : ledger à implémenter");
    }
}
