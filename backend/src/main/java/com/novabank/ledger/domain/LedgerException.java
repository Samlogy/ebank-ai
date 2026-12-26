package com.novabank.ledger.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

/** Refus d'une écriture. */
public class LedgerException extends BusinessException {

    private LedgerException(String code, HttpStatus status, String message) {
        super(code, status, message);
    }

    public static LedgerException notBalanced() {
        return new LedgerException("ENTRY_NOT_BALANCED", HttpStatus.UNPROCESSABLE_CONTENT,
                "Une écriture exige au moins deux postings non nuls, de somme nulle dans chaque devise");
    }

    public static LedgerException accountNotFound() {
        return new LedgerException("LEDGER_ACCOUNT_NOT_FOUND", HttpStatus.UNPROCESSABLE_CONTENT,
                "Compte du ledger introuvable");
    }

    public static LedgerException insufficientFunds() {
        return new LedgerException("INSUFFICIENT_FUNDS", HttpStatus.UNPROCESSABLE_CONTENT, "Solde insuffisant");
    }

    public static LedgerException entryNotFound() {
        return new LedgerException("ENTRY_NOT_FOUND", HttpStatus.NOT_FOUND, "Écriture introuvable");
    }

    public static LedgerException notReversible() {
        return new LedgerException("ENTRY_NOT_REVERSIBLE", HttpStatus.UNPROCESSABLE_CONTENT,
                "Une extourne ne s'extourne pas : passez une nouvelle écriture");
    }

    public static LedgerException alreadyReversed() {
        return new LedgerException("ENTRY_ALREADY_REVERSED", HttpStatus.CONFLICT, "Écriture déjà extournée");
    }
}
