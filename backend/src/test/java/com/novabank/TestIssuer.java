package com.novabank;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Émetteur OIDC minimal (découverte + JWKS) : permet de tester la vraie validation des JWT sans Keycloak. */
final class TestIssuer {

    static final TestIssuer INSTANCE = new TestIssuer();

    private final RSAKey key = newKey();
    private final HttpServer server;

    private TestIssuer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        serve("/realms/ebank/.well-known/openid-configuration", """
                {"issuer":"%1$s","jwks_uri":"%1$s/jwks","subject_types_supported":["public"]}""".formatted(uri()));
        serve("/realms/ebank/jwks", new JWKSet(key.toPublicJWK()).toString());
        server.start();
    }

    String uri() {
        return "http://localhost:" + server.getAddress().getPort() + "/realms/ebank";
    }

    String token(String issuer, String audience, Instant expiresAt) {
        return sign(key, issuer, audience, expiresAt);
    }

    /** Même {@code kid} mais autre clé : signature invalide. */
    String forgedToken() {
        return sign(newKey(), uri(), "ebank-api", Instant.now().plusSeconds(300));
    }

    private static String sign(RSAKey signingKey, String issuer, String audience, Instant expiresAt) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(),
                    new JWTClaimsSet.Builder().issuer(issuer).audience(audience).subject("alice-id")
                            .issueTime(Date.from(expiresAt.minusSeconds(300))).expirationTime(Date.from(expiresAt))
                            .claim("azp", "ebank-mobile")
                            .claim("preferred_username", "alice").claim("email", "alice@example.test")
                            .claim("realm_access", Map.of("roles", List.of("CUSTOMER", "offline_access")))
                            .build());
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID("test").generate();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void serve(String path, String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
    }
}
