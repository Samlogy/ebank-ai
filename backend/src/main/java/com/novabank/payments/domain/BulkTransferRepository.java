package com.novabank.payments.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Le plafond, commun à tous les virements, est dans {@link TransferRepository#sumExecutedSince}. */
public interface BulkTransferRepository {

    BulkTransfer save(BulkTransfer transfer);

    Optional<BulkTransfer> findByIdAndCustomerId(UUID id, UUID customerId);

    List<BulkTransfer> findByStatusAndCreatedAtBefore(TransferStatus status, Instant limit);
}
