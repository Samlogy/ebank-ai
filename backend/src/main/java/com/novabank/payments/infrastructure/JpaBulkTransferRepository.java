package com.novabank.payments.infrastructure;

import com.novabank.payments.domain.BulkTransfer;
import com.novabank.payments.domain.BulkTransferRepository;
import com.novabank.payments.domain.TransferStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

/** Les lignes sont toujours lues avec leur lot, en une requête. */
interface JpaBulkTransferRepository extends BulkTransferRepository, Repository<BulkTransfer, UUID> {

    @Override
    @EntityGraph(attributePaths = "lines")
    Optional<BulkTransfer> findByIdAndCustomerId(UUID id, UUID customerId);

    @Override
    @EntityGraph(attributePaths = "lines")
    List<BulkTransfer> findByStatusAndCreatedAtBefore(TransferStatus status, Instant limit);
}
