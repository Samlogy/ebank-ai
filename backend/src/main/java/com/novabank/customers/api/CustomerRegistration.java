package com.novabank.customers.api;

import java.util.UUID;

/** Création de clients sans connexion, pour les données de démonstration. */
public interface CustomerRegistration {

    boolean hasCustomers();

    /**
     * Même effet que la première connexion ; sans effet si le client existe déjà.
     *
     * @param subject identifiant Keycloak de l'utilisateur
     * @return identifiant du client
     */
    UUID register(String subject, String username, String email, String firstName, String lastName);
}
