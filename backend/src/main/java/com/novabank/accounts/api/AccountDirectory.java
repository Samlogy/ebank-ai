package com.novabank.accounts.api;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Comptes et pockets, pour les modules qui déplacent ou affichent de l'argent. */
public interface AccountDirectory {

    /**
     * Met en file les virements, ouvertures et clôtures d'un même client jusqu'à la fin de la transaction en cours.
     * À appeler avant de lire ses comptes : une pocket pourrait sinon être clôturée entre-temps.
     */
    void lock(UUID customerId);

    /** {@code ACCOUNT_NOT_FOUND} s'il n'existe pas ou appartient à un autre client. */
    PayableAccount ownAccount(UUID customerId, UUID accountId);

    /** {@code POCKET_NOT_FOUND} si elle n'existe pas ou appartient à un autre client. */
    PayableAccount ownPocket(UUID customerId, UUID pocketId);

    /** Compte de n'importe quel client, sauf s'il est clôturé. */
    Optional<PayableAccount> findByIban(String iban);

    /** Comme {@link #findByIban}, en une requête. Un IBAN inconnu est absent du résultat. */
    Map<String, PayableAccount> findByIbans(Set<String> ibans);

    /** Peut être débité. */
    boolean isActive(UUID ledgerAccountId);

    /** Peut être crédité : un compte bloqué, oui ; un compte ou une pocket clôturés, non. */
    boolean canReceive(UUID ledgerAccountId);

    /** Ceux de ces comptes qui passent {@link #canReceive}, en un nombre fixe de requêtes. */
    Set<UUID> receivable(Set<UUID> ledgerAccountIds);

    /** Un compte interne de la banque, ou inconnu, est absent du résultat. */
    Map<UUID, LedgerAccountOwner> ownersOf(Set<UUID> ledgerAccountIds);
}
