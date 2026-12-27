package com.novabank.payments.infrastructure;

import com.novabank.payments.domain.Transfer;
import com.novabank.payments.domain.TransferRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaTransferRepository extends TransferRepository, Repository<Transfer, UUID> {

    @Override
    @Query("""
            select coalesce(sum(t.amount), 0)
                + (select coalesce(sum(b.totalAmount), 0) from BulkTransfer b
                   where b.customerId = :customerId and b.status = EXECUTED and b.executedAt > :since)
            from Transfer t
            where t.customerId = :customerId and t.kind = TRANSFER and t.status = EXECUTED
            and t.executedAt > :since""")
    BigDecimal sumExecutedSince(UUID customerId, Instant since);
}
