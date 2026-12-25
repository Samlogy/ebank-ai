package com.novabank.accounts.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

public class AccountNotActiveException extends BusinessException {

    public AccountNotActiveException() {
        super("ACCOUNT_NOT_ACTIVE", HttpStatus.UNPROCESSABLE_CONTENT, "Ce compte n'est pas actif");
    }
}
