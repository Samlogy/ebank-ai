package com.novabank.accounts.api;

import java.util.UUID;

/**
 * Compte ou pocket derrière un compte du ledger, même clôturé.
 *
 * @param pocketId   {@code null} pour un compte
 * @param name       libellé choisi par le propriétaire : ne pas le montrer à un autre client
 * @param ibanMasked IBAN du compte, ou du compte qui contient la pocket
 */
public record LedgerAccountOwner(UUID customerId, UUID accountId, UUID pocketId, String name, String ibanMasked) {
}
