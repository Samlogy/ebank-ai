package com.novabank.accounts.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PocketRepository {

    List<Pocket> findByAccountIdInAndStatusOrderByCreatedAt(Collection<UUID> accountIds, PocketStatus status);

    Optional<Pocket> findByIdAndAccountId(UUID id, UUID accountId);

    /** Le client reste à vérifier sur le compte de la pocket. */
    Optional<Pocket> findById(UUID id);

    Optional<Pocket> findByLedgerAccountId(UUID ledgerAccountId);

    List<Pocket> findByLedgerAccountIdIn(Collection<UUID> ledgerAccountIds);

    Pocket save(Pocket pocket);
}
