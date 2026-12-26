package com.novabank.ledger.api;

import com.novabank.shared.api.Money;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface LedgerQueries {

    Money balanceOf(UUID ledgerAccountId);

    /** Un seul appel pour plusieurs comptes ; chaque ID demandé est présent dans le résultat, un ID inconnu est une erreur. */
    Map<UUID, Money> balancesOf(Set<UUID> ledgerAccountIds);
}
