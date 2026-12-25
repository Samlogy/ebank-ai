package com.novabank.accounts.application;

import com.novabank.accounts.domain.Pocket;
import com.novabank.shared.api.Money;

/** Une pocket et son solde, lu dans le ledger. */
public record PocketView(Pocket pocket, Money balance) {
}
