package com.novabank.payments.application;

import com.novabank.payments.domain.RequestedLine;
import java.util.List;
import java.util.UUID;

/**
 * Demande de virement groupé. Le nombre de lignes est contrôlé, pas leur contenu.
 *
 * @param label libellé du lot, ou {@code null}
 */
public record BulkTransferOrder(UUID sourceAccountId, String label, List<RequestedLine> lines) {
}
