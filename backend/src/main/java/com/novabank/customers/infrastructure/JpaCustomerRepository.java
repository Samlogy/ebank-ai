package com.novabank.customers.infrastructure;

import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerRepository;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaCustomerRepository extends CustomerRepository, Repository<Customer, UUID> {

    @Override
    default boolean insertIfAbsent(Customer customer) {
        return insertOrIgnore(customer) == 1;
    }

    /** ON CONFLICT : la requête concurrente perdante attend puis n'insère rien, sans erreur ni transaction annulée. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into customers.customer
                (id, keycloak_id, username, email, first_name, last_name, status, kyc_status,
                 created_at, updated_at, version)
            values
                (:#{#c.id()}, :#{#c.keycloakId()}, :#{#c.username()}, :#{#c.email()}, :#{#c.firstName()},
                 :#{#c.lastName()}, :#{#c.status().name()}, :#{#c.kycStatus().name()},
                 :#{#c.createdAt()}, :#{#c.updatedAt()}, 0)
            on conflict (keycloak_id) do nothing""")
    int insertOrIgnore(Customer c);
}
