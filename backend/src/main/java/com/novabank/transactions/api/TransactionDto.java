package com.novabank.transactions.api;

import com.novabank.shared.api.MoneyDto;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * @param accountId compte, ou compte qui contient la pocket
 * @param amount    toujours positif, le sens est dans {@code direction}
 */
@Schema(name = "Transaction")
record TransactionDto(UUID id, UUID accountId, UUID pocketId, Direction direction, MoneyDto amount, String label,
        String counterpartyName, String counterpartyIbanMasked, TransactionType type, String category, String merchant,
        Instant bookedAt, Reference reference) {

    /** @param id identifiant de l'opération d'origine, ex. le virement */
    @Schema(name = "TransactionReference")
    record Reference(String type, UUID id) {
    }

    static TransactionDto from(Transaction transaction) {
        return new TransactionDto(transaction.id(), transaction.accountId(), transaction.pocketId(),
                transaction.direction(), MoneyDto.from(transaction.amount()), transaction.label(),
                counterpartyName(transaction), transaction.counterpartyIbanMasked(), transaction.type(),
                transaction.category(), transaction.merchant(), transaction.bookedAt(),
                new Reference(transaction.referenceType(), transaction.referenceId()));
    }

    static String counterpartyName(Transaction transaction) {
        return transaction.counterpartyName() == null ? "NovaBank" : transaction.counterpartyName();
    }
}
