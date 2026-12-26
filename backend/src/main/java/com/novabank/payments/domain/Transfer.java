package com.novabank.payments.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Ordre de virement. L'argent ne bouge que dans le ledger, quand l'ordre est exécuté. */
@Entity
@Table(schema = "payments", name = "transfer")
public class Transfer {

    @Id
    private UUID id;
    private UUID customerId;
    @Enumerated(EnumType.STRING)
    private TransferKind kind;
    private UUID sourceLedgerAccountId;
    private UUID targetLedgerAccountId;
    private String targetName;
    @Column(precision = 19, scale = 4)
    private BigDecimal amount;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;
    private String label;
    @Enumerated(EnumType.STRING)
    private TransferStatus status;
    private String rejectionCode;
    private UUID journalEntryId;
    private Instant createdAt;
    private Instant executedAt;
    /** Objet et non primitif : {@code null} indique à Spring Data que le virement est nouveau. */
    @Version
    private Long version;

    protected Transfer() {
    }

    /**
     * @param targetName compte crédité, tel que le client peut le voir
     * @param label      libellé, ou {@code null}
     */
    public static Transfer create(UUID customerId, TransferKind kind, UUID sourceLedgerAccountId,
            UUID targetLedgerAccountId, String targetName, Money amount, String label) {
        if (sourceLedgerAccountId.equals(targetLedgerAccountId)) {
            throw TransferException.sameAccount();
        }
        Transfer transfer = new Transfer();
        transfer.id = UUID.randomUUID();
        transfer.customerId = customerId;
        transfer.kind = kind;
        transfer.sourceLedgerAccountId = sourceLedgerAccountId;
        transfer.targetLedgerAccountId = targetLedgerAccountId;
        transfer.targetName = targetName;
        transfer.amount = amount.amount();
        transfer.currency = amount.currency().getCurrencyCode();
        transfer.label = label;
        transfer.status = TransferStatus.CREATED;
        transfer.createdAt = now();
        return transfer;
    }

    public void awaitStrongAuthentication() {
        status = status.to(TransferStatus.PENDING_SCA);
    }

    public void execute(UUID entryId) {
        status = status.to(TransferStatus.EXECUTED);
        journalEntryId = entryId;
        executedAt = now();
    }

    public void reject(String code) {
        status = status.to(TransferStatus.REJECTED);
        rejectionCode = code;
    }

    public void expire() {
        status = status.to(TransferStatus.EXPIRED);
    }

    public boolean isPending() {
        return status == TransferStatus.PENDING_SCA;
    }

    public boolean isOlderThan(Duration age) {
        return createdAt.isBefore(Instant.now().minus(age));
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID id() {
        return id;
    }

    public UUID customerId() {
        return customerId;
    }

    public TransferKind kind() {
        return kind;
    }

    public UUID sourceLedgerAccountId() {
        return sourceLedgerAccountId;
    }

    public UUID targetLedgerAccountId() {
        return targetLedgerAccountId;
    }

    public String targetName() {
        return targetName;
    }

    public Money amount() {
        return new Money(amount, Currency.getInstance(currency));
    }

    /** @return le libellé, ou {@code null} */
    public String label() {
        return label;
    }

    public TransferStatus status() {
        return status;
    }

    /** @return la raison du refus, ou {@code null} */
    public String rejectionCode() {
        return rejectionCode;
    }

    public Instant createdAt() {
        return createdAt;
    }

    /** @return la date d'exécution, ou {@code null} */
    public Instant executedAt() {
        return executedAt;
    }

    @Override
    public String toString() {
        return "Transfer[id=%s, status=%s]".formatted(id, status);
    }
}
