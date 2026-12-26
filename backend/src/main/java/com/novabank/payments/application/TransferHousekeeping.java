package com.novabank.payments.application;

import com.novabank.payments.api.events.TransferExpired;
import com.novabank.payments.domain.IdempotencyStore;
import com.novabank.payments.domain.Transfer;
import com.novabank.payments.domain.TransferRepository;
import com.novabank.payments.domain.TransferStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Entretien périodique. Si un virement est confirmé au même instant, le passage échoue et recommence une minute après. */
@Component
public class TransferHousekeeping {

    private static final Duration KEY_LIFETIME = Duration.ofHours(24);

    private final TransferRepository transfers;
    private final IdempotencyStore responses;
    private final PaymentProperties properties;
    private final ApplicationEventPublisher events;

    TransferHousekeeping(TransferRepository transfers, IdempotencyStore responses, PaymentProperties properties,
            ApplicationEventPublisher events) {
        this.transfers = transfers;
        this.responses = responses;
        this.properties = properties;
        this.events = events;
    }

    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void expirePendingTransfers() {
        Instant limit = Instant.now().minus(properties.scaTimeout());
        for (Transfer transfer : transfers.findByStatusAndCreatedAtBefore(TransferStatus.PENDING_SCA, limit)) {
            transfer.expire();
            events.publishEvent(new TransferExpired(transfer.id(), transfer.customerId(), Instant.now()));
        }
    }

    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    @Transactional
    public void forgetOldResponses() {
        responses.deleteCreatedBefore(Instant.now().minus(KEY_LIFETIME));
    }
}
