package com.novabank.customers.api;

import com.novabank.customers.domain.Address;
import com.novabank.shared.api.Printable;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "Address")
record AddressDto(
        @NotBlank @Size(max = 120) @Printable String line1,
        @Size(max = 120) @Printable String line2,
        @NotBlank @Size(max = 12) @Printable String postalCode,
        @NotBlank @Size(max = 80) @Printable String city,
        @Schema(description = "ISO 3166-1 alpha-2", example = "FR")
        @NotNull @Pattern(regexp = "^[A-Z]{2}$", message = "code pays à 2 lettres majuscules attendu (ex. FR)")
        String country) {

    static AddressDto from(Address address) {
        return address == null ? null : new AddressDto(address.line1(), address.line2(), address.postalCode(),
                address.city(), address.country());
    }

    Address toDomain() {
        return new Address(line1, line2, postalCode, city, country);
    }

    @Override
    public String toString() {
        return "AddressDto[***]";
    }
}
