package com.novabank.transactions.application.demo;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.Map;

/** @param metadata voir {@link com.novabank.ledger.api.NewJournalEntry} */
record DemoOperation(Instant at, JournalEntryType type, Party from, Party to, Money amount, String label,
        Map<String, String> metadata) {

    /** Les comptes ouverts par le générateur. */
    enum Party {
        ALICE, ALICE_HOLIDAYS, ALICE_TAXES, BOB, BOB_CAR,
        /** Compte interne de la banque, en face des paiements vers l'extérieur. */
        BANK_MERCHANT_SETTLEMENT,
        /** Compte interne de la banque, en face des versements reçus de l'extérieur. */
        BANK_PAYROLL
    }
}
