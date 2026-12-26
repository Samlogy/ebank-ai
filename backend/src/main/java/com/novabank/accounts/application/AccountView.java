package com.novabank.accounts.application;

import com.novabank.accounts.domain.Account;
import com.novabank.shared.api.Money;
import java.util.List;

/** Un compte et ses pockets actives, avec leurs soldes lus dans le ledger. */
public record AccountView(Account account, Money mainBalance, List<PocketView> pockets) {

    public Money totalBalance() {
        return pockets.stream().map(PocketView::balance).reduce(mainBalance, Money::add);
    }
}
