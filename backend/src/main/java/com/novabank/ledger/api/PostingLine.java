package com.novabank.ledger.api;

import com.novabank.shared.api.Money;
import java.util.UUID;

/** @param amount signé : négatif pour un débit, positif pour un crédit */
public record PostingLine(UUID ledgerAccountId, Money amount) {
}
