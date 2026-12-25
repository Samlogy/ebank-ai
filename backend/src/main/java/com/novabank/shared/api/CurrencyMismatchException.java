package com.novabank.shared.api;

import java.util.Currency;
import org.springframework.http.HttpStatus;

public class CurrencyMismatchException extends BusinessException {

    public CurrencyMismatchException(Currency expected, Currency actual) {
        super("CURRENCY_MISMATCH", HttpStatus.UNPROCESSABLE_CONTENT,
                "Devises incompatibles : %s et %s".formatted(expected, actual));
    }
}
