package com.novabank.transactions.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Toujours lu par {@code customerId} : la transaction d'un autre client est introuvable. */
public interface TransactionRepository {

    /** D'après l'événement d'origine. Reprend la ligne si le mouvement est déjà connu. */
    void record(Transaction transaction);

    /**
     * D'après le ledger, relu plus tard. Ne touche ni à la contrepartie ni au commerçant déjà enregistrés : le
     * ledger ne connaît pas le second, et les noms ont pu changer depuis l'opération.
     */
    void rebuild(Transaction transaction);

    Optional<Transaction> find(UUID customerId, UUID id);

    /**
     * De la plus récente à la plus ancienne.
     *
     * @param after {@code null} pour commencer
     */
    List<Transaction> search(UUID customerId, TransactionFilter filter, Cursor after, int limit);
}
