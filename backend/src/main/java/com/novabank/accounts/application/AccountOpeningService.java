package com.novabank.accounts.application;

import com.novabank.accounts.api.AccountDirectory;
import com.novabank.accounts.api.AccountOpening;
import com.novabank.accounts.api.PayableAccount;
import com.novabank.accounts.domain.AccountStatus;
import com.novabank.accounts.domain.AccountType;
import com.novabank.shared.api.Money;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AccountOpeningService implements AccountOpening {

    private final AccountService accounts;
    private final PocketService pockets;
    private final AccountDirectory directory;

    AccountOpeningService(AccountService accounts, PocketService pockets, AccountDirectory directory) {
        this.accounts = accounts;
        this.pockets = pockets;
        this.directory = directory;
    }

    @Override
    @Transactional
    public PayableAccount openCheckingAccount(UUID customerId) {
        accounts.openCheckingAccount(customerId);
        return accounts.list(customerId).stream().map(AccountView::account)
                .filter(account -> account.type() == AccountType.CHECKING && account.status() != AccountStatus.CLOSED)
                .findFirst()
                .map(account -> directory.ownAccount(customerId, account.id())).orElseThrow();
    }

    @Override
    @Transactional
    public PayableAccount createPocket(UUID customerId, UUID accountId, String name, Money goal) {
        return directory.ownPocket(customerId, pockets.create(customerId, accountId, name, goal).pocket().id());
    }
}
