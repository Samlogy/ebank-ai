package com.novabank.payments.infrastructure;

import com.novabank.payments.domain.Transfer;
import com.novabank.payments.domain.TransferRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaTransferRepository extends TransferRepository, Repository<Transfer, UUID> {

    @Override
    @Query("""
            select coalesce(sum(t.amount), 0) from Transfer t
            where t.customerId = :customerId and t.kind = TRANSFER and t.status = EXECUTED
            and t.executedAt > :since""")
    BigDecimal sumExecutedSince(UUID customerId, Instant since);

    @Override
    @Modifying
    @Query("""
            update Transfer t set t.status = EXPIRED, t.version = t.version + 1
            where t.status = PENDING_SCA and t.createdAt < :limit""")
    int expirePendingCreatedBefore(Instant limit);
}
