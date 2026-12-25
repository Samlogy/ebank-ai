package com.novabank.customers.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Embeddable
public record Address(
        @Column(name = "address_line1") String line1,
        @Column(name = "address_line2") String line2,
        String postalCode,
        String city,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(length = 2) String country) {

    public Address {
        line2 = line2 == null || line2.isBlank() ? null : line2;
    }

    /** Le toString généré écrirait l'adresse en clair dans les logs. */
    @Override
    public String toString() {
        return "Address[***]";
    }
}
