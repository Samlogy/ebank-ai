package com.novabank.ledger.api;

import java.util.Currency;
import java.util.UUID;

public interface LedgerCommands {

    /**
     * Ouvre un compte à solde nul, dans la transaction de l'appelant.
     *
     * @param ownerId identifiant du compte client ou de la pocket
     * @return identifiant du compte ledger
     */
    UUID openLedgerAccount(LedgerOwnerType ownerType, UUID ownerId, Currency currency);
}
