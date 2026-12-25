package com.novabank.accounts.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Toute lecture passe par le client : un compte d'autrui est introuvable. */
public interface AccountRepository {

    List<Account> findByCustomerIdOrderByOpenedAt(UUID customerId);

    Optional<Account> findByIdAndCustomerId(UUID id, UUID customerId);

    long countByCustomerIdAndTypeAndStatusNot(UUID customerId, AccountType type, AccountStatus excluded);

    long nextAccountNumber();

    /** Met en file les ouvertures (comptes et pockets) d'un même client jusqu'à la fin de la transaction, pour compter sans se tromper. */
    void lockOpenings(UUID customerId);

    Account save(Account account);
}
