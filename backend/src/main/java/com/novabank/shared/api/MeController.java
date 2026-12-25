package com.novabank.shared.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
class MeController {

    /** {@link ClaimAccessor} couvre les deux modes : session web (OidcUser) et Bearer (Jwt). */
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Identité de l'utilisateur connecté")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "401", description = "Non authentifié", content = @Content)
    MeResponse me(@Parameter(hidden = true) @AuthenticationPrincipal ClaimAccessor principal,
            @Parameter(hidden = true) Authentication authentication) {
        return new MeResponse(
                principal.getClaimAsString("sub"),
                principal.getClaimAsString("preferred_username"),
                principal.getClaimAsString("email"),
                roles(authentication));
    }

    private static List<Role> roles(Authentication authentication) {
        Set<String> granted = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        return Arrays.stream(Role.values()).filter(role -> granted.contains(role.authority())).toList();
    }
}
