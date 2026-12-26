package com.novabank.ledger.api;

import com.novabank.ledger.api.events.LedgerEntryPosted;
import java.util.List;
import java.util.UUID;

/** Relecture du ledger, pour reconstruire une projection. */
public interface LedgerHistory {

    /**
     * Écritures par ordre d'identifiant et non de date, telles que publiées à l'origine, mais sans
     * {@code metadata} : le ledger ne les conserve pas.
     *
     * @param after dernière écriture déjà lue, ou {@code null} pour commencer
     */
    List<LedgerEntryPosted> entriesAfter(UUID after, int limit);
}
