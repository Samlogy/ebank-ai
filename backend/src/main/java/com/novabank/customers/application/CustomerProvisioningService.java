package com.novabank.customers.application;

import com.novabank.customers.api.events.CustomerRegistered;
import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerRepository;
import com.novabank.shared.api.Masking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Crée le profil à la première connexion (just-in-time provisioning). */
@Service
public class CustomerProvisioningService {

    private static final Logger log = LoggerFactory.getLogger(CustomerProvisioningService.class);

    private final CustomerRepository customers;
    private final ApplicationEventPublisher events;

    CustomerProvisioningService(CustomerRepository customers, ApplicationEventPublisher events) {
        this.customers = customers;
        this.events = events;
    }

    @Transactional
    public Customer findOrRegister(Identity identity) {
        return customers.findByKeycloakId(identity.subject()).orElseGet(() -> register(identity));
    }

    private Customer register(Identity identity) {
        Customer candidate = Customer.register(identity.subject(), identity.username(), identity.email(),
                identity.firstName(), identity.lastName());
        if (customers.insertIfAbsent(candidate)) {
            events.publishEvent(new CustomerRegistered(candidate.id(), candidate.createdAt()));
            log.info("Client créé : id={}, email={}", candidate.id(), Masking.email(candidate.email()));
            return candidate;
        }
        return customers.findByKeycloakId(identity.subject()).orElseThrow();
    }

    /** Identité lue dans le token vérifié. */
    public record Identity(String subject, String username, String email, String firstName, String lastName) {

        @Override
        public String toString() {
            return "Identity[subject=%s]".formatted(subject);
        }
    }
}
