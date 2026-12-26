package com.novabank.accounts.api;

import java.util.UUID;

/**
 * Compte ou pocket, vu par les virements.
 *
 * @param accountId compte, ou compte qui contient la pocket
 * @param name      libellé pour son propriétaire, IBAN masqué pour un compte trouvé par IBAN
 * @param active    pour une pocket : elle et son compte sont actifs
 */
public record PayableAccount(UUID ledgerAccountId, UUID customerId, UUID accountId, boolean pocket,
        String name, boolean active) {
}
