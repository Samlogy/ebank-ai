package com.novabank.ledger.api;

/** À qui appartient un compte du ledger. */
public enum LedgerOwnerType {
    CUSTOMER_ACCOUNT, POCKET,
    /** Compte de la banque (compensation, frais…) : le seul qui peut être négatif. */
    BANK_INTERNAL
}
