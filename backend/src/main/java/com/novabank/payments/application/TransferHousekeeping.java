package com.novabank.payments.application;

import com.novabank.payments.domain.IdempotencyStore;
import com.novabank.payments.domain.TransferRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Entretien périodique. Peut tourner sur plusieurs instances à la fois sans risque. */
@Component
public class TransferHousekeeping {

    private static final Duration KEY_LIFETIME = Duration.ofHours(24);

    private final TransferRepository transfers;
    private final IdempotencyStore responses;
    private final PaymentProperties properties;

    TransferHousekeeping(TransferRepository transfers, IdempotencyStore responses, PaymentProperties properties) {
        this.transfers = transfers;
        this.responses = responses;
        this.properties = properties;
    }

    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void expirePendingTransfers() {
        transfers.expirePendingCreatedBefore(Instant.now().minus(properties.scaTimeout()));
    }

    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void forgetOldResponses() {
        responses.deleteCreatedBefore(Instant.now().minus(KEY_LIFETIME));
    }
}
