package com.novabank.accounts.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.novabank.shared.api.MoneyRequest;
import com.novabank.shared.api.Printable;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Champ absent ou {@code null} : inchangé.
 *
 * @param notEditable tout autre champ reçu (balance, status…), pour le refuser
 */
record UpdatePocketRequest(
        // U : reconnaît aussi les espaces Unicode, que strip() retirerait ensuite.
        @Size(max = 40) @Printable
        @Pattern(regexp = "(?sU).*\\S.*", message = "ne doit pas être vide")
        String name,
        @Valid MoneyRequest goalAmount,
        @Schema(hidden = true) @JsonAnySetter Map<String, Object> notEditable) {

    UpdatePocketRequest {
        notEditable = notEditable == null ? Map.of() : notEditable;
    }
}
