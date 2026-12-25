package com.novabank.shared.infrastructure.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Origine publique du front Angular, sans slash final. */
@Validated
@ConfigurationProperties("novabank.web")
record WebProperties(@NotBlank String baseUrl) {
}
