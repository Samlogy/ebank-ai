package com.novabank.customers.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

/**
 * Champ absent ou {@code null} : inchangé.
 *
 * @param notEditable tout autre champ reçu (email, status…), pour le refuser au lieu de l'ignorer en silence
 */
record UpdateProfileRequest(
        @Schema(example = "+33612345678")
        @Pattern(regexp = "^\\+[1-9]\\d{7,14}$", message = "format international attendu (ex. +33612345678)")
        String phone,
        @Valid AddressDto address,
        @Schema(hidden = true) @JsonAnySetter Map<String, Object> notEditable) {

    UpdateProfileRequest {
        notEditable = notEditable == null ? Map.of() : notEditable;
    }

    @Override
    public String toString() {
        return "UpdateProfileRequest[***]";
    }
}
