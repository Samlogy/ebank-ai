package com.novabank.accounts.infrastructure;

import com.novabank.accounts.domain.Account;
import com.novabank.accounts.domain.AccountRepository;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaAccountRepository extends AccountRepository, Repository<Account, UUID> {

    @Override
    @Query(nativeQuery = true, value = "select nextval('accounts.account_number_seq')")
    long nextAccountNumber();

    @Override
    default void lockCustomerAccounts(UUID customerId) {
        advisoryLock("accounts.open:" + customerId);
    }

    /** Verrou PostgreSQL libéré à la fin de la transaction ; converti en texte car JPA ne sait pas lire {@code void}. */
    @Query(nativeQuery = true, value = "select cast(pg_advisory_xact_lock(hashtextextended(:key, 0)) as text)")
    String advisoryLock(String key);
}
