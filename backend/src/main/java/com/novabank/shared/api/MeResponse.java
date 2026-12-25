package com.novabank.shared.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record MeResponse(
        @Schema(description = "subject Keycloak (sub)") String id,
        String username,
        String email,
        List<Role> roles) {
}
