package com.novabank.customers.domain;

import java.util.Optional;
import java.util.UUID;

public interface CustomerRepository {

    long count();

    Optional<Customer> findById(UUID id);

    Optional<Customer> findByKeycloakId(String keycloakId);

    /** @return {@code false} si un profil existe déjà pour ce {@code keycloakId}, même créé au même instant */
    boolean insertIfAbsent(Customer customer);
}
