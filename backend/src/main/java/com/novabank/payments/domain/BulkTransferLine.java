package com.novabank.payments.domain;

import com.novabank.shared.api.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/** Une ligne suit toujours l'état de son lot : tout ou rien (ADR-0005). */
@Entity
@Table(schema = "payments", name = "bulk_transfer_line")
public class BulkTransferLine {

    @Id
    private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bulk_transfer_id")
    private BulkTransfer bulkTransfer;
    private int lineNo;
    private UUID targetLedgerAccountId;
    private String ibanMasked;
    @Column(precision = 19, scale = 4)
    private BigDecimal amount;
    private String label;
    @Enumerated(EnumType.STRING)
    private TransferStatus status;
    private String errorCode;

    protected BulkTransferLine() {
    }

    BulkTransferLine(BulkTransfer bulkTransfer, int lineNo, BulkTransferCheck.Line line) {
        this.id = UUID.randomUUID();
        this.bulkTransfer = bulkTransfer;
        this.lineNo = lineNo;
        this.targetLedgerAccountId = line.targetLedgerAccountId();
        this.ibanMasked = line.ibanMasked();
        this.amount = line.amount().amount();
        this.label = line.label();
        this.status = bulkTransfer.status();
    }

    void follow(TransferStatus bulkStatus) {
        status = bulkStatus;
    }

    void blame(String code) {
        errorCode = code;
    }

    /** À partir de 1, dans l'ordre de la demande. */
    public int lineNo() {
        return lineNo;
    }

    public UUID targetLedgerAccountId() {
        return targetLedgerAccountId;
    }

    public String ibanMasked() {
        return ibanMasked;
    }

    public Money amount() {
        return new Money(amount, bulkTransfer.total().currency());
    }

    /** @return le libellé, ou {@code null} */
    public String label() {
        return label;
    }

    public TransferStatus status() {
        return status;
    }

    /** @return pourquoi cette ligne a fait refuser le lot, ou {@code null} */
    public String errorCode() {
        return errorCode;
    }
}
