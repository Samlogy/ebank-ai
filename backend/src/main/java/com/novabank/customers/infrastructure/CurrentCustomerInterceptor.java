package com.novabank.customers.infrastructure;

import com.novabank.customers.application.CustomerProvisioningService;
import com.novabank.customers.application.CustomerProvisioningService.Identity;
import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerNotActiveException;
import com.novabank.shared.api.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Rattache chaque appel API d'un utilisateur {@code CUSTOMER} à son profil, créé au premier appel. */
@Component
class CurrentCustomerInterceptor implements HandlerInterceptor {

    static final String CUSTOMER_ID = CurrentCustomerInterceptor.class.getName() + ".id";

    /** Lectures permises à un client suspendu : sans elles, le front ne pourrait pas lui expliquer sa situation. */
    private static final Set<String> READABLE_WHEN_INACTIVE = Set.of("/api/v1/me", "/api/v1/customers/me");

    private final CustomerProvisioningService provisioning;

    CurrentCustomerInterceptor(CustomerProvisioningService provisioning) {
        this.provisioning = provisioning;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!isCustomer(authentication)) {
            return true;
        }
        if (!(authentication.getPrincipal() instanceof ClaimAccessor claims)) {
            // Sans claims, impossible de vérifier le statut du client : on refuse plutôt que de laisser passer.
            throw new AccessDeniedException("Identité du client illisible");
        }
        Customer customer = provisioning.findOrRegister(new Identity(
                claims.getClaimAsString("sub"),
                claims.getClaimAsString("preferred_username"),
                claims.getClaimAsString("email"),
                claims.getClaimAsString("given_name"),
                claims.getClaimAsString("family_name")));
        if (!customer.isActive() && !isReadableWhenInactive(request)) {
            throw new CustomerNotActiveException();
        }
        request.setAttribute(CUSTOMER_ID, customer.id());
        return true;
    }

    private static boolean isCustomer(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(granted -> Role.CUSTOMER.authority().equals(granted.getAuthority()));
    }

    private static boolean isReadableWhenInactive(HttpServletRequest request) {
        return HttpMethod.GET.matches(request.getMethod())
                && READABLE_WHEN_INACTIVE.contains(request.getRequestURI());
    }
}
