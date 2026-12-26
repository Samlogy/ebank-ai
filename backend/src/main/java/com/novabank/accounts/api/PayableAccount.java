package com.novabank.accounts.api;

import java.util.UUID;

/**
 * Compte ou pocket, vu par les virements. Sans nom ni IBAN.
 *
 * @param accountId compte, ou compte qui contient la pocket
 * @param active    pour une pocket : elle et son compte sont actifs
 */
public record PayableAccount(UUID ledgerAccountId, UUID customerId, UUID accountId, boolean pocket,
        boolean active) {
}
