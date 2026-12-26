package com.novabank.ledger.api;

/** Nature d'une écriture. {@code REVERSAL} est réservé à {@link LedgerCommands#reverse}. */
public enum JournalEntryType {
    TRANSFER, POCKET_MOVE, CARD_PAYMENT, SALARY, FEE, OTHER, REVERSAL
}
