package com.novabank.ledger.domain;

import com.novabank.shared.api.Money;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Aucune méthode ne modifie ni ne supprime une écriture. */
public interface LedgerRepository {

    /** Enregistre le compte et son solde nul. */
    void open(LedgerAccount account);

    void append(JournalEntry entry);

    Optional<JournalEntry> findEntry(UUID entryId);

    boolean isReversed(UUID entryId);

    /** Sans verrou, pour l'affichage. Un compte inconnu est absent du résultat. */
    Map<UUID, Money> readBalances(Set<UUID> ledgerAccountIds);

    /**
     * Réserve les soldes jusqu'à la fin de la transaction, toujours dans l'ordre des ID : deux écritures croisées
     * s'attendent au lieu de se bloquer mutuellement. Un compte inconnu est absent du résultat.
     */
    List<LedgerBalance> lockBalances(Set<UUID> ledgerAccountIds);
}
