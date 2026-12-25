package com.novabank.customers.api;

import java.util.UUID;

/** Informations client utiles aux autres modules. */
public interface CustomerDirectory {

    /** Prénom et nom, ou l'identifiant de connexion si Keycloak ne les a pas fournis. */
    String displayNameOf(UUID customerId);
}
