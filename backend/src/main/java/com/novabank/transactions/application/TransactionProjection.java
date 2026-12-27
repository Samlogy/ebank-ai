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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Traduit les écritures du ledger en mouvements lisibles par chaque client concerné. */
@Component
class TransactionProjection {

    /** Taille de la colonne : un nom plus long bloquerait l'historique des deux clients. */
    private static final int MAX_NAME = 255;

    private final AccountDirectory accounts;
    private final CustomerDirectory customers;

    TransactionProjection(AccountDirectory accounts, CustomerDirectory customers) {
        this.accounts = accounts;
        this.customers = customers;
    }

    /**
     * Un mouvement par compte ou pocket de client. Les comptes internes de la banque n'en ont pas.
     * Triés par identifiant : l'événement et la reconstruction verrouillent ainsi les lignes dans le même ordre.
     */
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
        transactions.sort(Comparator.comparing(Transaction::id));
        return transactions;
    }

    private Counterparty counterparty(LedgerEntryPosted entry, LedgerAccountOwner owner, Money amount,
            Map<UUID, Money> movements, Map<UUID, LedgerAccountOwner> owners, Map<UUID, String> names) {
        String external = entry.metadata().getOrDefault(NewJournalEntry.MERCHANT,
                entry.metadata().get(NewJournalEntry.COUNTERPARTY));
        if (external != null) {
            return new Counterparty(external, null);
        }
        // Sans les comptes de la banque : un virement avec frais reste un virement vers son bénéficiaire.
        List<LedgerAccountOwner> opposite = movements.entrySet().stream()
                .filter(movement -> sign(movement.getValue()) == -sign(amount))
                .map(movement -> owners.get(movement.getKey())).filter(Objects::nonNull).toList();
        if (opposite.isEmpty()) {
            return new Counterparty(null, null);
        }
        if (opposite.size() > 1) {
            return new Counterparty("Plusieurs comptes", null);
        }
        LedgerAccountOwner other = opposite.getFirst();
        if (other.customerId().equals(owner.customerId())) {
            return new Counterparty(other.name(), other.pocketId() == null ? other.ibanMasked() : null);
        }
        // Le titulaire, pas le libellé du compte ni de la pocket : ceux-là sont privés.
        return new Counterparty(names.computeIfAbsent(other.customerId(),
                id -> customers.fullNameOf(id).orElse("Client NovaBank")), other.ibanMasked());
    }

    private static Transaction transaction(LedgerEntryPosted entry, UUID ledgerAccountId, LedgerAccountOwner owner,
            Money amount, Counterparty counterparty) {
        boolean credit = sign(amount) > 0;
        return new Transaction(Transaction.idOf(entry.entryId(), ledgerAccountId), owner.customerId(),
                owner.accountId(), owner.pocketId(), entry.entryId(), ledgerAccountId,
                credit ? Direction.IN : Direction.OUT, credit ? amount : amount.negate(), label(entry, credit),
                counterparty.name(), counterparty.ibanMasked(), type(entry.type()), null,
                truncate(entry.metadata().get(NewJournalEntry.MERCHANT)), entry.occurredAt(), entry.referenceType(),
                entry.referenceId());
    }

    private static String label(LedgerEntryPosted entry, boolean credit) {
        String description = description(entry, credit);
        boolean described = description != null && !description.isBlank();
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
        return entry.type() == JournalEntryType.REVERSAL ? label + description : description;
    }

    /** Celui qui a payé un virement groupé voit le nombre de lignes, et les bénéficiaires le libellé du lot. */
    private static String description(LedgerEntryPosted entry, boolean credit) {
        boolean payer = credit == (entry.type() == JournalEntryType.REVERSAL);
        if (!NewJournalEntry.BULK_TRANSFER.equals(entry.referenceType()) || !payer) {
            return entry.description();
        }
        return "Virement groupé (%d)".formatted(entry.postings().size() - 1);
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

    private static String truncate(String name) {
        return name == null || name.length() <= MAX_NAME ? name : name.substring(0, MAX_NAME);
    }

    private static int sign(Money amount) {
        return amount.amount().signum();
    }

    /** @param name {@code null} pour la banque */
    private record Counterparty(String name, String ibanMasked) {

        Counterparty {
            name = truncate(name);
        }
    }
}
