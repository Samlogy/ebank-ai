package com.novabank.shared.api;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.stereotype.Component;

/** Indique si l'utilisateur s'est authentifié avec un code OTP ({@code acr}, défini par Keycloak). */
@Component
public class StrongAuthentication {

    /** Niveau demandé à Keycloak et attendu dans le jeton ; voir {@code acr.loa.map} dans le realm. */
    public static final String ACR = "otp";

    /** En-tête {@code WWW-Authenticate} d'une réponse qui réclame ce niveau (RFC 9470). */
    public static final String CHALLENGE =
            "Bearer error=\"insufficient_user_authentication\", acr_values=\"" + ACR + "\"";

    public boolean isPresent() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof ClaimAccessor claims
                && ACR.equals(claims.getClaimAsString("acr"));
    }
}
