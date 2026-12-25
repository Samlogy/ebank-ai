package com.novabank.customers.api;

import io.swagger.v3.oas.annotations.Parameter;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injecte l'identifiant ({@link java.util.UUID}) du client connecté dans un controller.
 * Il vient toujours du {@code SecurityContext} ; un utilisateur sans profil client reçoit un 403.
 */
@Documented
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Parameter(hidden = true)
public @interface CurrentCustomer {
}
