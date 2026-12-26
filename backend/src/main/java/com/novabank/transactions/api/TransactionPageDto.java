package com.novabank.transactions.api;

import com.novabank.transactions.application.TransactionPage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** @param nextCursor à renvoyer pour la page suivante ; {@code null} sur la dernière */
@Schema(name = "TransactionPage")
record TransactionPageDto(List<TransactionDto> items, String nextCursor) {

    static TransactionPageDto from(TransactionPage page) {
        return new TransactionPageDto(page.items().stream().map(TransactionDto::from).toList(), page.nextCursor());
    }
}
