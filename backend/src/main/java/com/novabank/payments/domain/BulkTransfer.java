package com.novabank.payments.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Virement vers plusieurs comptes, exécuté en entier ou pas du tout (ADR-0005). */
@Entity
@Table(schema = "payments", name = "bulk_transfer")
public class BulkTransfer {

    public static final int MIN_LINES = 2;
    public static final int MAX_LINES = 50;

    /** Au-delà, un code OTP est exigé quel que soit le montant. */
    static final int MAX_LINES_WITHOUT_OTP = 10;

    @Id
    private UUID id;
    private UUID customerId;
    private UUID sourceLedgerAccountId;
    @Column(precision = 19, scale = 4)
    private BigDecimal totalAmount;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String currency;
    private String label;
    @Enumerated(EnumType.STRING)
    private TransferStatus status;
    private String rejectionCode;
    private int lineCount;
    private UUID journalEntryId;
    private Instant createdAt;
    private Instant executedAt;
    /** Objet et non primitif : {@code null} indique à Spring Data que le lot est nouveau. */
    @Version
    private Long version;
    @OneToMany(mappedBy = "bulkTransfer", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<BulkTransferLine> lines = new ArrayList<>();

    protected BulkTransfer() {
    }

    /**
     * @param label libellé du lot, visible par tous les bénéficiaires, ou {@code null}
     * @param check contrôle sans erreur
     */
    public static BulkTransfer create(UUID customerId, UUID sourceLedgerAccountId, String label,
            BulkTransferCheck check) {
        if (!check.isValid()) {
            throw BulkTransferException.invalidLines(check.errors());
        }
        int count = check.lines().size();
        if (count < MIN_LINES || count > MAX_LINES) {
            throw new IllegalArgumentException("Un virement groupé a de %d à %d lignes, et non %d"
                    .formatted(MIN_LINES, MAX_LINES, count));
        }
        BulkTransfer transfer = new BulkTransfer();
        transfer.id = UUID.randomUUID();
        transfer.customerId = customerId;
        transfer.sourceLedgerAccountId = sourceLedgerAccountId;
        transfer.totalAmount = check.total().amount();
        transfer.currency = check.total().currency().getCurrencyCode();
        transfer.label = label;
        transfer.status = TransferStatus.CREATED;
        transfer.lineCount = count;
        transfer.createdAt = now();
        for (BulkTransferCheck.Line line : check.lines()) {
            transfer.lines.add(new BulkTransferLine(transfer, transfer.lines.size() + 1, line));
        }
        return transfer;
    }

    /** @param amountThreshold au-delà de ce total, un code OTP est exigé */
    public boolean needsStrongAuthentication(BigDecimal amountThreshold) {
        return totalAmount.compareTo(amountThreshold) > 0 || lineCount > MAX_LINES_WITHOUT_OTP;
    }

    public void awaitStrongAuthentication() {
        become(TransferStatus.PENDING_SCA);
    }

    public void execute(UUID entryId) {
        become(TransferStatus.EXECUTED);
        journalEntryId = entryId;
        executedAt = now();
    }

    /** Refus du lot entier, ex. {@code INSUFFICIENT_FUNDS}. */
    public void reject(String code) {
        become(TransferStatus.REJECTED);
        rejectionCode = code;
    }

    /** Refus du lot à cause de certains bénéficiaires, ex. un compte clôturé avant la confirmation. */
    public void reject(String code, Collection<UUID> targetLedgerAccountIds) {
        reject(code);
        lines.stream().filter(line -> targetLedgerAccountIds.contains(line.targetLedgerAccountId()))
                .forEach(line -> line.blame(code));
    }

    public void expire() {
        become(TransferStatus.EXPIRED);
    }

    private void become(TransferStatus next) {
        status = status.to(next);
        lines.forEach(line -> line.follow(next));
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

    public UUID sourceLedgerAccountId() {
        return sourceLedgerAccountId;
    }

    public Money total() {
        return new Money(totalAmount, Currency.getInstance(currency));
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

    public List<BulkTransferLine> lines() {
        return List.copyOf(lines);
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
        return "BulkTransfer[id=%s, status=%s]".formatted(id, status);
    }
}
