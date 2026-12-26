package com.novabank.shared.infrastructure.security;

import com.novabank.shared.api.StrongAuthentication;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

/**
 * Connexion web, avec un code OTP si l'adresse contient {@code ?step_up=true}.
 * {@code return_to} est la page du front où revenir ensuite, au lieu du tableau de bord.
 */
final class StepUpLogin implements OAuth2AuthorizationRequestResolver, AuthenticationSuccessHandler {

    static final String RETURN_TO = "novabank.returnTo";

    private static final String DEFAULT_PAGE = "/dashboard";
    /** Chemin interne seulement : une adresse externe permettrait un hameçonnage après la connexion. */
    private static final Pattern INTERNAL_PATH = Pattern.compile("(/[A-Za-z0-9-]+)+");

    private final OAuth2AuthorizationRequestResolver standard;
    private final String webUrl;

    StepUpLogin(ClientRegistrationRepository registrations, String webUrl) {
        this.standard = new DefaultOAuth2AuthorizationRequestResolver(registrations);
        this.webUrl = webUrl;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return withStepUp(request, standard.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        return withStepUp(request, standard.resolve(request, registrationId));
    }

    private static OAuth2AuthorizationRequest withStepUp(HttpServletRequest request,
            OAuth2AuthorizationRequest login) {
        if (login == null) {
            return null;
        }
        // Remplacé à chaque connexion : une demande abandonnée ne doit pas détourner la suivante.
        String returnTo = request.getParameter("return_to");
        request.getSession().setAttribute(RETURN_TO,
                returnTo != null && INTERNAL_PATH.matcher(returnTo).matches() ? returnTo : DEFAULT_PAGE);
        if (!"true".equals(request.getParameter("step_up"))) {
            return login;
        }
        return OAuth2AuthorizationRequest.from(login)
                .additionalParameters(parameters -> parameters.put("acr_values", StrongAuthentication.ACR))
                .build();
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        HttpSession session = request.getSession();
        Object returnTo = session.getAttribute(RETURN_TO);
        session.removeAttribute(RETURN_TO);
        response.sendRedirect(webUrl + (returnTo == null ? DEFAULT_PAGE : returnTo));
    }
}
