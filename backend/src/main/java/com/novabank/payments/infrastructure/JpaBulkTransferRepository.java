package com.novabank.payments.infrastructure;

import com.novabank.payments.domain.BulkTransfer;
import com.novabank.payments.domain.BulkTransferRepository;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface JpaBulkTransferRepository extends BulkTransferRepository, Repository<BulkTransfer, UUID> {
}
