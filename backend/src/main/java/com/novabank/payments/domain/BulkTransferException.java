package com.novabank.payments.domain;

import com.novabank.shared.api.BusinessException;
import java.util.List;
import org.springframework.http.HttpStatus;

/** Virement groupé refusé avant d'être enregistré. Les refus communs à tout virement : {@link TransferException}. */
public class BulkTransferException extends BusinessException {

    private final transient List<BulkTransferCheck.Finding> errors;

    private BulkTransferException(String code, HttpStatus status, String message,
            List<BulkTransferCheck.Finding> errors) {
        super(code, status, message);
        this.errors = List.copyOf(errors);
    }

    public static BulkTransferException notFound() {
        return new BulkTransferException("BULK_TRANSFER_NOT_FOUND", HttpStatus.NOT_FOUND,
                "Virement groupé introuvable", List.of());
    }

    public static BulkTransferException invalidLines(List<BulkTransferCheck.Finding> errors) {
        return new BulkTransferException("INVALID_LINES", HttpStatus.UNPROCESSABLE_CONTENT,
                "Rien n'a été exécuté : des lignes sont en erreur", errors);
    }

    /** Vide, sauf pour {@link #invalidLines}. */
    public List<BulkTransferCheck.Finding> errors() {
        return errors;
    }
}
