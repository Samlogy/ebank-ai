package com.novabank.payments.domain;

import java.util.UUID;

/**
 * Compte trouvé à partir d'un IBAN.
 *
 * @param own    il appartient au client qui paie
 * @param active ne compte que pour un compte du client : un refus révélerait le blocage du compte d'un tiers
 */
public record Beneficiary(UUID ledgerAccountId, boolean own, boolean active, String ibanMasked) {
}
