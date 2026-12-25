package com.novabank.shared.api;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Texte sans caractère de contrôle : PostgreSQL refuse le caractère nul, la réponse serait un 500. */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = {})
@Pattern(regexp = "^\\P{Cntrl}*$")
@ReportAsSingleViolation
public @interface Printable {

    String message() default "caractères de contrôle interdits";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
