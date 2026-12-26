package com.novabank.customers.domain;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Profil métier du client ; les identifiants de connexion restent dans Keycloak. */
@Entity
@Table(schema = "customers", name = "customer")
public class Customer {

    @Id
    private UUID id;
    private String keycloakId;
    private String username;
    private String email;
    private String firstName;
    private String lastName;
    private String phone;
    @Embedded
    private Address address;
    @Enumerated(EnumType.STRING)
    private CustomerStatus status;
    @Enumerated(EnumType.STRING)
    private KycStatus kycStatus;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;

    protected Customer() {
    }

    public static Customer register(String keycloakId, String username, String email, String firstName,
            String lastName) {
        Customer customer = new Customer();
        customer.id = UUID.randomUUID();
        customer.keycloakId = Objects.requireNonNull(keycloakId, "keycloakId");
        customer.username = username;
        customer.email = email;
        customer.firstName = firstName;
        customer.lastName = lastName;
        customer.status = CustomerStatus.ACTIVE;
        customer.kycStatus = KycStatus.NOT_STARTED;
        customer.createdAt = now();
        customer.updatedAt = customer.createdAt;
        return customer;
    }

    /**
     * Un argument {@code null} laisse le champ inchangé.
     *
     * @return les noms des champs réellement modifiés
     * @throws CustomerNotActiveException si le client est suspendu ou clôturé
     */
    public List<String> updateContact(String newPhone, Address newAddress) {
        if (!isActive()) {
            throw new CustomerNotActiveException();
        }
        List<String> changed = new ArrayList<>();
        if (newPhone != null && !newPhone.equals(phone)) {
            phone = newPhone;
            changed.add("phone");
        }
        if (newAddress != null && !newAddress.equals(address)) {
            address = newAddress;
            changed.add("address");
        }
        if (!changed.isEmpty()) {
            updatedAt = now();
        }
        return List.copyOf(changed);
    }

    public boolean isActive() {
        return status == CustomerStatus.ACTIVE;
    }

    public String displayName() {
        return fullName().orElse(username);
    }

    /** Vide si Keycloak n'a fourni ni prénom ni nom. */
    public Optional<String> fullName() {
        return Optional.of(Stream.of(firstName, lastName).filter(Objects::nonNull).collect(Collectors.joining(" ")))
                .filter(name -> !name.isBlank());
    }

    /** Précision de PostgreSQL : la valeur relue est identique à la valeur écrite. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public String keycloakId() {
        return keycloakId;
    }

    public String username() {
        return username;
    }

    public String email() {
        return email;
    }

    public String firstName() {
        return firstName;
    }

    public String lastName() {
        return lastName;
    }

    public String phone() {
        return phone;
    }

    public Address address() {
        return address;
    }

    public CustomerStatus status() {
        return status;
    }

    public KycStatus kycStatus() {
        return kycStatus;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "Customer[id=%s, status=%s]".formatted(id, status);
    }
}
