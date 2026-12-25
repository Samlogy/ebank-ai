package com.novabank.customers.api;

import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerStatus;
import com.novabank.customers.domain.KycStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

record CustomerProfile(
        UUID id,
        String username,
        String email,
        String firstName,
        String lastName,
        @Schema(example = "+33612345678") String phone,
        AddressDto address,
        CustomerStatus status,
        KycStatus kycStatus,
        Instant createdAt) {

    static CustomerProfile from(Customer customer) {
        return new CustomerProfile(customer.id(), customer.username(), customer.email(), customer.firstName(),
                customer.lastName(), customer.phone(), AddressDto.from(customer.address()), customer.status(),
                customer.kycStatus(), customer.createdAt());
    }

    @Override
    public String toString() {
        return "CustomerProfile[id=%s]".formatted(id);
    }
}
