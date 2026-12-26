package com.novabank.ledger.api;

import java.util.Currency;
import java.util.UUID;

/**
 * Écritures du ledger, toutes dans la transaction de l'appelant.
 * Un refus est une {@link com.novabank.shared.api.BusinessException}, avec le code indiqué.
 * Il condamne la transaction, même si l'appelant attrape l'exception : enregistrer le rejet dans une autre.
 */
public interface LedgerCommands {

    /**
     * Ouvre un compte à solde nul.
     *
     * @param ownerId identifiant du compte client ou de la pocket
     * @return identifiant du compte ledger
     */
    UUID openLedgerAccount(LedgerOwnerType ownerType, UUID ownerId, Currency currency);

    /**
     * Passe une écriture, met les soldes à jour et publie {@code LedgerEntryPosted}.
     * Pas d'idempotence ici : deux appels passent deux écritures, même avec la même référence.
     * <ul>
     * <li>{@code ENTRY_NOT_BALANCED} : moins de deux postings, un posting nul, ou une somme non nulle dans une devise ;</li>
     * <li>{@code LEDGER_ACCOUNT_NOT_FOUND} : compte inconnu ;</li>
     * <li>{@code INSUFFICIENT_FUNDS} : un compte autre que {@code BANK_INTERNAL} deviendrait négatif ;</li>
     * <li>{@code CURRENCY_MISMATCH} : devise différente de celle du compte.</li>
     * </ul>
     *
     * @return identifiant de l'écriture
     */
    UUID post(NewJournalEntry entry);

    /**
     * Passe l'écriture inverse ; l'écriture d'origine ne change pas.
     * <ul>
     * <li>{@code ENTRY_NOT_FOUND} : écriture inconnue ;</li>
     * <li>{@code ENTRY_NOT_REVERSIBLE} : c'est déjà une extourne ;</li>
     * <li>{@code ENTRY_ALREADY_REVERSED} : déjà extournée ;</li>
     * <li>{@code INSUFFICIENT_FUNDS} : le bénéficiaire a déjà dépensé l'argent.</li>
     * </ul>
     *
     * @return identifiant de la nouvelle écriture
     */
    UUID reverse(UUID entryId);
}
