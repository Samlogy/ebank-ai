package com.novabank.payments.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferRepository {

    Transfer save(Transfer transfer);

    Optional<Transfer> findByIdAndCustomerId(UUID id, UUID customerId);

    /** Total des virements, simples et groupés, exécutés depuis {@code since}, hors mouvements avec les pockets. */
    BigDecimal sumExecutedSince(UUID customerId, Instant since);

    List<Transfer> findByStatusAndCreatedAtBefore(TransferStatus status, Instant limit);
}
