package com.novabank.accounts.api;

import com.novabank.shared.api.Money;
import java.util.UUID;

/** Ouverture de comptes et de pockets par un autre module, avec les mêmes règles que pour le client. */
public interface AccountOpening {

    /** @return le compte courant du client, ouvert s'il n'existait pas */
    PayableAccount openCheckingAccount(UUID customerId);

    /** @param goal objectif, ou {@code null} */
    PayableAccount createPocket(UUID customerId, UUID accountId, String name, Money goal);
}
