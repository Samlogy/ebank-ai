package com.novabank.accounts.application;

import com.novabank.accounts.api.AccountDirectory;
import com.novabank.accounts.api.PayableAccount;
import com.novabank.accounts.domain.Account;
import com.novabank.accounts.domain.AccountNotFoundException;
import com.novabank.accounts.domain.AccountRepository;
import com.novabank.accounts.domain.AccountStatus;
import com.novabank.accounts.domain.Pocket;
import com.novabank.accounts.domain.PocketException;
import com.novabank.accounts.domain.PocketRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountDirectoryService implements AccountDirectory {

    private final AccountRepository accounts;
    private final PocketRepository pockets;

    AccountDirectoryService(AccountRepository accounts, PocketRepository pockets) {
        this.accounts = accounts;
        this.pockets = pockets;
    }

    /** {@code MANDATORY} : hors d'une transaction, le verrou serait rendu aussitôt. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(UUID customerId) {
        accounts.lockCustomerAccounts(customerId);
    }

    @Override
    @Transactional(readOnly = true)
    public PayableAccount ownAccount(UUID customerId, UUID accountId) {
        return accounts.findByIdAndCustomerId(accountId, customerId)
                .map(account -> payable(account, account.label()))
                .orElseThrow(AccountNotFoundException::new);
    }

    @Override
    @Transactional(readOnly = true)
    public PayableAccount ownPocket(UUID customerId, UUID pocketId) {
        return pockets.findById(pocketId).flatMap(pocket -> accounts
                        .findByIdAndCustomerId(pocket.accountId(), customerId).map(account -> payable(pocket, account)))
                .orElseThrow(PocketException::notFound);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PayableAccount> findByIban(String iban) {
        // Jamais le libellé : ce compte peut appartenir à un autre client.
        return accounts.findByIbanAndStatusNot(iban, AccountStatus.CLOSED)
                .map(account -> payable(account, account.iban().masked()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID ledgerAccountId) {
        return check(ledgerAccountId, account -> account.status() == AccountStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canReceive(UUID ledgerAccountId) {
        return check(ledgerAccountId, account -> account.status() != AccountStatus.CLOSED);
    }

    /** Pour une pocket : elle doit être active, et son compte remplir la condition. */
    private boolean check(UUID ledgerAccountId, Predicate<Account> condition) {
        return accounts.findByLedgerAccountId(ledgerAccountId)
                .or(() -> pockets.findByLedgerAccountId(ledgerAccountId).filter(Pocket::isActive)
                        .flatMap(pocket -> accounts.findById(pocket.accountId())))
                .filter(condition).isPresent();
    }

    private static PayableAccount payable(Account account, String name) {
        return new PayableAccount(account.ledgerAccountId(), account.customerId(), account.id(), false, name,
                account.status() == AccountStatus.ACTIVE);
    }

    private static PayableAccount payable(Pocket pocket, Account account) {
        return new PayableAccount(pocket.ledgerAccountId(), account.customerId(), account.id(), true, pocket.name(),
                pocket.isActive() && account.status() == AccountStatus.ACTIVE);
    }
}
