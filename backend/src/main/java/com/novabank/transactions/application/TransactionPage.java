package com.novabank.transactions.application;

import com.novabank.transactions.domain.Transaction;
import java.util.List;

/** @param nextCursor {@code null} sur la dernière page */
public record TransactionPage(List<Transaction> items, String nextCursor) {
}
