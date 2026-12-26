package com.novabank.ledger.application;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerCommands;
import com.novabank.ledger.api.LedgerOwnerType;
import com.novabank.ledger.api.LedgerQueries;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.ledger.domain.JournalEntry;
import com.novabank.ledger.domain.LedgerAccount;
import com.novabank.ledger.domain.LedgerBalance;
import com.novabank.ledger.domain.LedgerException;
import com.novabank.ledger.domain.LedgerRepository;
import com.novabank.ledger.domain.Movement;
import com.novabank.ledger.domain.OwnerType;
import com.novabank.shared.api.Money;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService implements LedgerCommands, LedgerQueries {

    private final LedgerRepository ledger;
    private final ApplicationEventPublisher events;

    LedgerService(LedgerRepository ledger, ApplicationEventPublisher events) {
        this.ledger = ledger;
        this.events = events;
    }

    @Override
    @Transactional
    public UUID openLedgerAccount(LedgerOwnerType ownerType, UUID ownerId, Currency currency) {
        LedgerAccount account = LedgerAccount.open(OwnerType.valueOf(ownerType.name()), ownerId, currency);
        ledger.open(account);
        return account.id();
    }

    @Override
    @Transactional
    public UUID post(NewJournalEntry request) {
        JournalEntry entry = JournalEntry.of(request.type().name(), request.referenceType(), request.referenceId(),
                request.description(), request.postings().stream()
                        .map(line -> new Movement(line.ledgerAccountId(), line.amount())).toList(),
                request.occurredAt());
        return write(entry, lockBalances(entry), request.metadata());
    }

    @Override
    @Transactional
    public UUID reverse(UUID entryId) {
        JournalEntry reversal = ledger.findEntry(entryId).orElseThrow(LedgerException::entryNotFound).reverse();
        // Verrou avant le contrôle : deux extournes simultanées de la même écriture passeraient sinon ensemble.
        List<LedgerBalance> balances = lockBalances(reversal);
        if (ledger.isReversed(entryId)) {
            throw LedgerException.alreadyReversed();
        }
        return write(reversal, balances, Map.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Money balanceOf(UUID ledgerAccountId) {
        return balancesOf(Set.of(ledgerAccountId)).get(ledgerAccountId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Money> balancesOf(Set<UUID> ledgerAccountIds) {
        Map<UUID, Money> balances = ledger.readBalances(ledgerAccountIds);
        if (balances.size() != ledgerAccountIds.size()) {
            // Donnée incohérente et non erreur du client : afficher 0 € cacherait le problème.
            throw new IllegalStateException("Comptes absents du ledger : %d sur %d"
                    .formatted(ledgerAccountIds.size() - balances.size(), ledgerAccountIds.size()));
        }
        return balances;
    }

    private List<LedgerBalance> lockBalances(JournalEntry entry) {
        Set<UUID> ids = entry.ledgerAccountIds();
        List<LedgerBalance> balances = ledger.lockBalances(ids);
        if (balances.size() != ids.size()) {
            throw LedgerException.accountNotFound();
        }
        return balances;
    }

    private UUID write(JournalEntry entry, List<LedgerBalance> balances, Map<String, String> metadata) {
        balances.forEach(balance -> balance.apply(entry));
        ledger.append(entry);
        events.publishEvent(new LedgerEntryPosted(entry.id(), JournalEntryType.valueOf(entry.type()),
                entry.reversalOf(), entry.referenceType(), entry.referenceId(), entry.description(), entry.movements().stream()
                        .map(movement -> new PostingLine(movement.ledgerAccountId(), movement.amount())).toList(),
                metadata, entry.occurredAt()));
        return entry.id();
    }
}
