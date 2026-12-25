package com.novabank.accounts.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

public class AccountLimitReachedException extends BusinessException {

    public AccountLimitReachedException(AccountType type) {
        super("ACCOUNT_LIMIT_REACHED", HttpStatus.CONFLICT,
                "Nombre maximal atteint pour ce type de compte : %d".formatted(type.maxPerCustomer()));
    }
}
