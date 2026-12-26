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
        return accounts.findByIdAndCustomerId(accountId, customerId).map(AccountDirectoryService::payable)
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
        return accounts.findByIbanAndStatusNot(iban, AccountStatus.CLOSED).map(AccountDirectoryService::payable);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID ledgerAccountId) {
        return accounts.findByLedgerAccountId(ledgerAccountId).map(AccountDirectoryService::payable)
                .or(() -> pockets.findByLedgerAccountId(ledgerAccountId).flatMap(pocket -> accounts
                        .findById(pocket.accountId()).map(account -> payable(pocket, account))))
                .map(PayableAccount::active).orElse(false);
    }

    private static PayableAccount payable(Account account) {
        return new PayableAccount(account.ledgerAccountId(), account.customerId(), account.id(), false,
                account.status() == AccountStatus.ACTIVE);
    }

    private static PayableAccount payable(Pocket pocket, Account account) {
        return new PayableAccount(pocket.ledgerAccountId(), account.customerId(), account.id(), true,
                pocket.isActive() && account.status() == AccountStatus.ACTIVE);
    }
}
