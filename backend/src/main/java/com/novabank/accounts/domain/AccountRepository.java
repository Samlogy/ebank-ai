package com.novabank.accounts.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Pour l'API client, lire par {@code customerId} : un compte d'autrui est introuvable. */
public interface AccountRepository {

    List<Account> findByCustomerIdOrderByOpenedAt(UUID customerId);

    Optional<Account> findByIdAndCustomerId(UUID id, UUID customerId);

    /** Réservé aux virements : seul accès, avec la version groupée, au compte d'un autre client. */
    Optional<Account> findByIbanAndStatusNot(String iban, AccountStatus excluded);

    /** Même réserve que {@link #findByIbanAndStatusNot}. */
    List<Account> findByIbanInAndStatusNot(Collection<String> ibans, AccountStatus excluded);

    Optional<Account> findByLedgerAccountId(UUID ledgerAccountId);

    List<Account> findByLedgerAccountIdIn(Collection<UUID> ledgerAccountIds);

    Optional<Account> findById(UUID id);

    List<Account> findByIdIn(Collection<UUID> ids);

    long countByCustomerIdAndTypeAndStatusNot(UUID customerId, AccountType type, AccountStatus excluded);

    /**
     * Met en file les opérations d'un même client sur ses comptes et pockets, jusqu'à la fin de la transaction.
     * Sans ce verrou, deux demandes simultanées passeraient ensemble les contrôles de limite et de nom.
     */
    void lockCustomerAccounts(UUID customerId);

    Account save(Account account);
}
