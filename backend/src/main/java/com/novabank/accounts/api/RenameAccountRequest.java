package com.novabank.accounts.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.novabank.shared.api.Printable;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** @param notEditable tout autre champ reçu (iban, type…), pour le refuser */
record RenameAccountRequest(
        @NotBlank @Size(max = 60) @Printable String label,
        @Schema(hidden = true) @JsonAnySetter Map<String, Object> notEditable) {

    RenameAccountRequest {
        notEditable = notEditable == null ? Map.of() : notEditable;
    }
}
