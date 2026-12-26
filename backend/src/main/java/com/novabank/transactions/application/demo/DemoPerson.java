package com.novabank.transactions.application.demo;

import com.novabank.transactions.application.demo.DemoOperation.Party;
import java.util.List;

/**
 * Client de démonstration et ses opérations régulières. Montants en centimes.
 *
 * @param subject identifiant Keycloak, fixé dans {@code infra/keycloak/ebank-realm.json}
 */
record DemoPerson(Party account, String subject, String username, String firstName, String lastName, long salary,
        String employer, long rent, String landlord, List<Subscription> subscriptions, List<Saving> savings) {

    /** Paiement par carte du même montant, le même jour de chaque mois. */
    record Subscription(String merchant, String label, int day, long amount) {
    }

    /** Pocket alimentée chaque mois. */
    record Saving(Party pocket, String name, long goal, long amount) {
    }

    static final DemoPerson ALICE = new DemoPerson(Party.ALICE, "a11ce000-0000-4000-8000-000000000001", "alice",
            "Alice", "Martin", 285_000, "Ateliers Lumière", 82_000, "Agence du Parc",
            List.of(new Subscription("Netflix", "CB NETFLIX.COM", 3, 1_349),
                    new Subscription("Spotify", "CB SPOTIFY P2B4 STOCKHOLM", 8, 1_214),
                    new Subscription("Free Mobile", "CB FREE MOBILE", 11, 1_999),
                    new Subscription("EDF", "CB EDF CLIENTS PARTICULIERS", 15, 6_450)),
            List.of(new Saving(Party.ALICE_HOLIDAYS, "Vacances", 200_000, 15_000),
                    new Saving(Party.ALICE_TAXES, "Impôts", 120_000, 8_000)));

    static final DemoPerson BOB = new DemoPerson(Party.BOB, "b0b00000-0000-4000-8000-000000000002", "bob",
            "Bob", "Durand", 262_000, "Transports Rivière", 69_000, "Régie Bellevue",
            List.of(new Subscription("Canal+", "CB CANAL PLUS", 4, 2_299),
                    new Subscription("Basic-Fit", "CB BASIC FIT 0881", 7, 2_499),
                    new Subscription("Orange", "CB ORANGE SA", 12, 3_999)),
            List.of(new Saving(Party.BOB_CAR, "Voiture", 500_000, 12_000)));

    static final List<DemoPerson> ALL = List.of(ALICE, BOB);

    String email() {
        return username + "@novabank.test";
    }
}
