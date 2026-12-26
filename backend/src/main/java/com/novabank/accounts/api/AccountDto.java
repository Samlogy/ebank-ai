package com.novabank.accounts.api;

import com.novabank.accounts.application.AccountView;
import com.novabank.accounts.domain.Account;
import com.novabank.accounts.domain.AccountStatus;
import com.novabank.accounts.domain.AccountType;
import com.novabank.shared.api.MoneyDto;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(name = "Account")
record AccountDto(
        UUID id,
        AccountType type,
        String label,
        @Schema(example = "FR76 **** **** **** **** ***0 189") String ibanMasked,
        String bic,
        @Schema(example = "EUR") String currency,
        AccountStatus status,
        MoneyDto mainBalance,
        MoneyDto totalBalance,
        List<PocketDto> pockets) {

    static AccountDto from(AccountView view) {
        Account account = view.account();
        return new AccountDto(account.id(), account.type(), account.label(), account.iban().masked(), account.bic(),
                account.currency(), account.status(), MoneyDto.from(view.mainBalance()),
                MoneyDto.from(view.totalBalance()), view.pockets().stream().map(PocketDto::from).toList());
    }
}
