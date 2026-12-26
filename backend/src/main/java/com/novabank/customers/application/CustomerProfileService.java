package com.novabank.customers.application;

import com.novabank.customers.api.CustomerDirectory;
import com.novabank.customers.api.events.CustomerProfileUpdated;
import com.novabank.customers.domain.Address;
import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerProfileService implements CustomerDirectory {

    private static final Logger log = LoggerFactory.getLogger(CustomerProfileService.class);

    private final CustomerRepository customers;
    private final ApplicationEventPublisher events;

    CustomerProfileService(CustomerRepository customers, ApplicationEventPublisher events) {
        this.customers = customers;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public Customer get(UUID customerId) {
        return customers.findById(customerId).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public String displayNameOf(UUID customerId) {
        return get(customerId).displayName();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> fullNameOf(UUID customerId) {
        return get(customerId).fullName();
    }

    /** {@code null} laisse le champ inchangé. */
    @Transactional
    public Customer updateContact(UUID customerId, String phone, Address address) {
        Customer customer = get(customerId);
        List<String> changedFields = customer.updateContact(phone, address);
        if (!changedFields.isEmpty()) {
            events.publishEvent(new CustomerProfileUpdated(customerId, changedFields, customer.updatedAt()));
            log.info("Profil modifié : id={}, champs={}", customerId, changedFields);
        }
        return customer;
    }
}
