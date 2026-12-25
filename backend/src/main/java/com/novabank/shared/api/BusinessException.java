package com.novabank.shared.api;

import java.util.Objects;
import org.springframework.http.HttpStatus;

/** Erreur métier traduite en ProblemDetail, avec un code stable (ex. {@code INSUFFICIENT_FUNDS}). */
public class BusinessException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    public BusinessException(String code, HttpStatus status, String message) {
        super(message);
        this.code = Objects.requireNonNull(code, "code");
        this.status = Objects.requireNonNull(status, "status");
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
