package com.novabank.payments.domain;

import com.novabank.shared.api.BusinessException;
import org.springframework.http.HttpStatus;

/** Virement refusé avant d'être enregistré. */
public class TransferException extends BusinessException {

    private TransferException(String code, HttpStatus status, String message) {
        super(code, status, message);
    }

    public static TransferException notFound() {
        return new TransferException("TRANSFER_NOT_FOUND", HttpStatus.NOT_FOUND, "Virement introuvable");
    }

    public static TransferException pocketNotInAccount() {
        return new TransferException("POCKET_NOT_FOUND", HttpStatus.NOT_FOUND, "Pocket introuvable dans ce compte");
    }

    public static TransferException sameAccount() {
        return unprocessable("SAME_ACCOUNT", "Le compte débité et le compte crédité sont identiques");
    }

    public static TransferException accountNotActive() {
        return unprocessable("ACCOUNT_NOT_ACTIVE", "Ce compte ou cette pocket n'est pas actif");
    }

    public static TransferException beneficiaryNotFound() {
        return unprocessable("BENEFICIARY_NOT_FOUND", "Aucun compte NovaBank ne correspond à cet IBAN");
    }

    public static TransferException dailyLimitExceeded() {
        return unprocessable("DAILY_LIMIT_EXCEEDED", "Plafond de virement sur 24 heures dépassé");
    }

    public static TransferException idempotencyKeyReused() {
        return unprocessable("IDEMPOTENCY_KEY_REUSED", "Cette clé a déjà servi pour une autre demande");
    }

    private static TransferException unprocessable(String code, String message) {
        return new TransferException(code, HttpStatus.UNPROCESSABLE_CONTENT, message);
    }
}
