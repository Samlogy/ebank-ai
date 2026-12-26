package com.novabank.transactions.api;

import com.novabank.shared.api.Money;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionFilter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;

/** Format attendu par Excel en français : point-virgule, virgule décimale, BOM pour les accents. */
final class TransactionCsv {

    private static final String HEADER =
            "\uFEFFDate;Libellé;Contrepartie;IBAN de la contrepartie;Type;Catégorie;Montant;Devise\r\n";

    private final Writer writer;

    TransactionCsv(Writer writer) throws IOException {
        this.writer = writer;
        writer.write(HEADER);
    }

    void write(Transaction transaction) {
        Money amount = transaction.direction() == Direction.OUT ? transaction.amount().negate() : transaction.amount();
        try {
            writer.write(String.join(";", transaction.bookedAt().atZone(TransactionFilter.ZONE).toLocalDate().toString(),
                    text(transaction.label()), text(TransactionDto.counterpartyName(transaction)),
                    text(transaction.counterpartyIbanMasked()), transaction.type().name(), text(transaction.category()),
                    amount.amount().toPlainString().replace('.', ','), amount.currency().getCurrencyCode()));
            writer.write("\r\n");
        } catch (IOException disconnected) {
            throw new UncheckedIOException(disconnected);
        }
    }

    /**
     * Une apostrophe neutralise une formule : le libellé peut venir d'un autre client, et un tableur exécuterait
     * {@code =HYPERLINK(…)}.
     */
    private static String text(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String safe = "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
