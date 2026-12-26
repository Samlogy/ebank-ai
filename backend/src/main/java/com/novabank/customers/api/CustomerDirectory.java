package com.novabank.customers.api;

import java.util.Optional;
import java.util.UUID;

/** Informations client utiles aux autres modules. */
public interface CustomerDirectory {

    /** Prénom et nom, ou l'identifiant de connexion si Keycloak ne les a pas fournis. */
    String displayNameOf(UUID customerId);

    /** Prénom et nom, à montrer à un autre client. Jamais l'identifiant de connexion : vide si le nom est inconnu. */
    Optional<String> fullNameOf(UUID customerId);
}
