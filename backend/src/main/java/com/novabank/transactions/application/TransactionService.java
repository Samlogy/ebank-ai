package com.novabank.transactions.application;

import com.novabank.transactions.api.events.TransactionsExported;
import com.novabank.transactions.domain.Cursor;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionException;
import com.novabank.transactions.domain.TransactionFilter;
import com.novabank.transactions.domain.TransactionRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class TransactionService {

    private static final int EXPORT_MAX_ROWS = 10_000;
    private static final int EXPORT_PAGE = 1_000;

    private final TransactionRepository transactions;
    private final ApplicationEventPublisher events;
    private final TransactionOperations transaction;

    TransactionService(TransactionRepository transactions, ApplicationEventPublisher events,
            TransactionOperations transaction) {
        this.transactions = transactions;
        this.events = events;
        this.transaction = transaction;
    }

    /** @param cursor {@code null} pour la première page */
    @Transactional(readOnly = true)
    public TransactionPage search(UUID customerId, TransactionFilter filter, String cursor, int limit) {
        // Une de plus que demandé, pour savoir s'il y a une page suivante.
        List<Transaction> found = transactions.search(customerId, filter,
                cursor == null ? null : Cursor.decode(cursor), limit + 1);
        if (found.size() <= limit) {
            return new TransactionPage(found, null);
        }
        return new TransactionPage(found.subList(0, limit), Cursor.after(found.get(limit - 1)).encode());
    }

    @Transactional(readOnly = true)
    public Transaction get(UUID customerId, UUID transactionId) {
        return transactions.find(customerId, transactionId).orElseThrow(TransactionException::notFound);
    }

    /**
     * Donne au plus 10 000 transactions, les plus récentes d'abord. Lit page par page, sans transaction commune :
     * un client lent ne garde ni la liste en mémoire, ni une connexion à la base.
     */
    public void export(UUID customerId, TransactionFilter filter, Consumer<Transaction> row) {
        // Avant l'envoi : un téléchargement interrompu a quand même livré des données.
        transaction.executeWithoutResult(status -> events.publishEvent(
                new TransactionsExported(customerId, filter.accountId(), filter.from(), filter.before(), Instant.now())));
        Cursor after = null;
        for (int sent = 0; sent < EXPORT_MAX_ROWS; sent += EXPORT_PAGE) {
            List<Transaction> page = transactions.search(customerId, filter, after, EXPORT_PAGE);
            page.forEach(row);
            if (page.size() < EXPORT_PAGE) {
                return;
            }
            after = Cursor.after(page.getLast());
        }
    }
}
