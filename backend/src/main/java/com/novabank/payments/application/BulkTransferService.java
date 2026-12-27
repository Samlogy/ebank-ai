package com.novabank.payments.application;

import com.novabank.payments.domain.BulkTransferCheck;
import com.novabank.payments.domain.BulkTransferException;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Virements groupés d'un client, tout ou rien (ADR-0005).
 *
 * <p>TODO SPEC-006 🧠 : zone réservée au développeur (CLAUDE.md §5). Seules les signatures sont écrites, pour l'API.
 * Le comportement attendu est dans {@code BulkTransfersIntegrationTest}. {@link TransferHousekeeping} doit aussi
 * faire expirer les lots en attente.
 */
@Service
public class BulkTransferService {

    /** Contrôle les lignes sans rien créer. Les erreurs sont dans le résultat, pas dans une exception. */
    public BulkTransferCheck preview(UUID customerId, BulkTransferOrder order) {
        throw new UnsupportedOperationException("SPEC-006 : à écrire");
    }

    /**
     * @param key    clé d'idempotence : la même demande renvoyée reçoit la même réponse
     * @param strong le client s'est authentifié avec un code OTP
     * @return un lot {@code EXECUTED}, {@code REJECTED} faute de solde, ou {@code PENDING_SCA}
     * @throws BulkTransferException {@code INVALID_LINES}, avec toutes les erreurs : rien n'est exécuté
     */
    public BulkTransferView create(UUID customerId, UUID key, BulkTransferOrder order, boolean strong) {
        throw new UnsupportedOperationException("SPEC-006 : à écrire");
    }

    /** Exécute un lot en attente. Sans code OTP, il reste {@code PENDING_SCA} ; déjà terminé, il est renvoyé tel quel. */
    public BulkTransferView confirm(UUID customerId, UUID key, UUID bulkTransferId, boolean strong) {
        throw new UnsupportedOperationException("SPEC-006 : à écrire");
    }

    public BulkTransferView get(UUID customerId, UUID bulkTransferId) {
        throw new UnsupportedOperationException("SPEC-006 : à écrire");
    }
}
