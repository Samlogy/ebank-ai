package com.novabank.transactions.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

public class TransactionException extends BusinessException {

    private TransactionException(String code, HttpStatus status, String message) {
        super(code, status, message);
    }

    public static TransactionException notFound() {
        return new TransactionException("TRANSACTION_NOT_FOUND", HttpStatus.NOT_FOUND, "Transaction introuvable");
    }

    public static TransactionException invalidPeriod() {
        return new TransactionException("INVALID_PERIOD", HttpStatus.BAD_REQUEST,
                "La date de début doit précéder la date de fin, avec 24 mois d'écart au maximum");
    }

    public static TransactionException invalidAmountRange() {
        return new TransactionException("INVALID_AMOUNT_RANGE", HttpStatus.BAD_REQUEST,
                "Le montant minimum dépasse le montant maximum");
    }

    public static TransactionException invalidCursor() {
        return new TransactionException("INVALID_CURSOR", HttpStatus.BAD_REQUEST, "Curseur invalide");
    }
}
