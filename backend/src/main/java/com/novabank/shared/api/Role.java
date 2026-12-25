package com.novabank.shared.api;

/** Rôles du realm Keycloak reconnus par l'application. */
public enum Role {
    CUSTOMER, ADVISOR, ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}
