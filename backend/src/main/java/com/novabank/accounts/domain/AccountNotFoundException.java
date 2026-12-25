package com.novabank.accounts.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

/** Compte inexistant ou appartenant à un autre client : la réponse ne permet pas de les distinguer. */
public class AccountNotFoundException extends BusinessException {

    public AccountNotFoundException() {
        super("ACCOUNT_NOT_FOUND", HttpStatus.NOT_FOUND, "Compte introuvable");
    }
}
