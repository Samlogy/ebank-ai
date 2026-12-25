package com.novabank.accounts.application;

import com.novabank.accounts.domain.Account;
import com.novabank.shared.api.Money;

/** Un compte et son solde, lu dans le ledger. */
public record AccountView(Account account, Money mainBalance) {

    /** Les pockets s'y ajouteront (SPEC-003, AC-6). */
    public Money totalBalance() {
        return mainBalance;
    }
}
