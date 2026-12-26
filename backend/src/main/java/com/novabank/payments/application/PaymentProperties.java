package com.novabank.payments.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param dailyLimit   total des virements d'un client sur 24 h glissantes, en euros
 * @param scaThreshold au-delà de ce montant, un code OTP est exigé
 * @param scaTimeout   délai pour saisir ce code
 */
@Validated
@ConfigurationProperties("novabank.payments")
public record PaymentProperties(@NotNull @Positive BigDecimal dailyLimit, @NotNull @Positive BigDecimal scaThreshold,
        @NotNull Duration scaTimeout) {
}
