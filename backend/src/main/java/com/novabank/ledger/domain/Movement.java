package com.novabank.ledger.domain;

import com.novabank.shared.api.Money;
import java.util.UUID;

/** @param amount signé : négatif pour un débit, positif pour un crédit */
public record Movement(UUID ledgerAccountId, Money amount) {
}
