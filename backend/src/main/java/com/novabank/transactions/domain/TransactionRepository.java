package com.novabank.transactions.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Toujours lu par {@code customerId} : la transaction d'un autre client est introuvable. */
public interface TransactionRepository {

    /**
     * Crée la ligne, ou la remet à jour si le mouvement est déjà connu. Un commerçant ou une catégorie déjà
     * enregistrés sont gardés : le ledger, relu lors d'une reconstruction, ne les connaît pas.
     */
    void save(Transaction transaction);

    Optional<Transaction> find(UUID customerId, UUID id);

    /**
     * De la plus récente à la plus ancienne.
     *
     * @param after {@code null} pour commencer
     */
    List<Transaction> search(UUID customerId, TransactionFilter filter, Cursor after, int limit);
}
