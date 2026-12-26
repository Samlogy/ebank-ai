package com.novabank.accounts.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

/** Règles métier des pockets. */
public class PocketException extends BusinessException {

    private PocketException(String code, HttpStatus status, String message) {
        super(code, status, message);
    }

    public static PocketException notFound() {
        return new PocketException("POCKET_NOT_FOUND", HttpStatus.NOT_FOUND, "Pocket introuvable");
    }

    public static PocketException closed() {
        return new PocketException("POCKET_CLOSED", HttpStatus.CONFLICT, "Cette pocket est clôturée");
    }

    public static PocketException notEmpty() {
        return new PocketException("POCKET_NOT_EMPTY", HttpStatus.CONFLICT,
                "Videz la pocket avant de la clôturer");
    }

    public static PocketException nameTaken() {
        return new PocketException("POCKET_NAME_TAKEN", HttpStatus.CONFLICT,
                "Une pocket porte déjà ce nom dans ce compte");
    }

    public static PocketException limitReached() {
        return new PocketException("POCKET_LIMIT_REACHED", HttpStatus.CONFLICT,
                "Nombre maximal de pockets atteint pour ce compte : %d".formatted(Pocket.MAX_PER_ACCOUNT));
    }
}
