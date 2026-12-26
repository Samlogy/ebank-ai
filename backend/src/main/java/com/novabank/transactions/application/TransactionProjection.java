package com.novabank.transactions.application;

import com.novabank.accounts.api.AccountDirectory;
import com.novabank.accounts.api.LedgerAccountOwner;
import com.novabank.customers.api.CustomerDirectory;
import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.NewJournalEntry;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.shared.api.Money;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Traduit les écritures du ledger en mouvements lisibles par chaque client concerné. */
@Component
class TransactionProjection {

    private final AccountDirectory accounts;
    private final CustomerDirectory customers;

    TransactionProjection(AccountDirectory accounts, CustomerDirectory customers) {
        this.accounts = accounts;
        this.customers = customers;
    }

    /** Un mouvement par compte ou pocket de client. Les comptes internes de la banque n'en ont pas. */
    List<Transaction> of(Collection<LedgerEntryPosted> entries) {
        Map<UUID, LedgerAccountOwner> owners = accounts.ownersOf(entries.stream()
                .flatMap(entry -> entry.postings().stream()).map(PostingLine::ledgerAccountId)
                .collect(Collectors.toSet()));
        Map<UUID, String> names = new HashMap<>();
        List<Transaction> transactions = new ArrayList<>();
        for (LedgerEntryPosted entry : entries) {
            Map<UUID, Money> movements = new LinkedHashMap<>();
            entry.postings().forEach(line -> movements.merge(line.ledgerAccountId(), line.amount(), Money::add));
            movements.forEach((ledgerAccountId, amount) -> {
                LedgerAccountOwner owner = owners.get(ledgerAccountId);
                if (owner != null && sign(amount) != 0) {
                    Counterparty counterparty = counterparty(entry, owner, amount, movements, owners, names);
                    transactions.add(transaction(entry, ledgerAccountId, owner, amount, counterparty));
                }
            });
        }
        return transactions;
    }

    private Counterparty counterparty(LedgerEntryPosted entry, LedgerAccountOwner owner, Money amount,
            Map<UUID, Money> movements, Map<UUID, LedgerAccountOwner> owners, Map<UUID, String> names) {
        String external = entry.metadata().getOrDefault(NewJournalEntry.MERCHANT,
                entry.metadata().get(NewJournalEntry.COUNTERPARTY));
        if (external != null) {
            return new Counterparty(external, null);
        }
        List<UUID> opposite = movements.entrySet().stream()
                .filter(movement -> sign(movement.getValue()) == -sign(amount)).map(Map.Entry::getKey).toList();
        if (opposite.size() > 1) {
            return new Counterparty("Plusieurs comptes", null);
        }
        LedgerAccountOwner other = owners.get(opposite.getFirst());
        if (other == null) {
            return new Counterparty(null, null);
        }
        if (other.customerId().equals(owner.customerId())) {
            return new Counterparty(other.name(), other.pocketId() == null ? other.ibanMasked() : null);
        }
        // Le titulaire, pas le libellé du compte ni de la pocket : ceux-là sont privés.
        return new Counterparty(names.computeIfAbsent(other.customerId(), customers::displayNameOf), other.ibanMasked());
    }

    private static Transaction transaction(LedgerEntryPosted entry, UUID ledgerAccountId, LedgerAccountOwner owner,
            Money amount, Counterparty counterparty) {
        boolean credit = sign(amount) > 0;
        return new Transaction(Transaction.idOf(entry.entryId(), ledgerAccountId), owner.customerId(),
                owner.accountId(), owner.pocketId(), entry.entryId(), ledgerAccountId,
                credit ? Direction.IN : Direction.OUT, credit ? amount : amount.negate(), label(entry),
                counterparty.name(), counterparty.ibanMasked(), type(entry.type()), null,
                entry.metadata().get(NewJournalEntry.MERCHANT), entry.occurredAt(), entry.referenceType(),
                entry.referenceId());
    }

    private static String label(LedgerEntryPosted entry) {
        boolean described = entry.description() != null && !entry.description().isBlank();
        String label = switch (entry.type()) {
            case TRANSFER -> "Virement";
            case POCKET_MOVE -> "Mouvement de pocket";
            case CARD_PAYMENT -> "Paiement par carte";
            case SALARY -> "Salaire";
            case FEE -> "Frais";
            case OTHER -> "Opération";
            case REVERSAL -> described ? "Annulation : " : "Annulation";
        };
        if (!described) {
            return label;
        }
        return entry.type() == JournalEntryType.REVERSAL ? label + entry.description() : entry.description();
    }

    private static TransactionType type(JournalEntryType type) {
        return switch (type) {
            case TRANSFER -> TransactionType.TRANSFER;
            case POCKET_MOVE -> TransactionType.POCKET_MOVE;
            case CARD_PAYMENT -> TransactionType.CARD_PAYMENT;
            case SALARY -> TransactionType.SALARY;
            case FEE -> TransactionType.FEE;
            case OTHER, REVERSAL -> TransactionType.OTHER;
        };
    }

    private static int sign(Money amount) {
        return amount.amount().signum();
    }

    /** @param name {@code null} pour la banque */
    private record Counterparty(String name, String ibanMasked) {
    }
}
