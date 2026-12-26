package com.novabank.transactions.infrastructure;

import com.novabank.shared.api.Money;
import com.novabank.transactions.domain.Cursor;
import com.novabank.transactions.domain.Direction;
import com.novabank.transactions.domain.Transaction;
import com.novabank.transactions.domain.TransactionFilter;
import com.novabank.transactions.domain.TransactionRepository;
import com.novabank.transactions.domain.TransactionType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** En SQL et non en JPA : filtres facultatifs, recherche en français et reprise d'une ligne existante. */
@Repository
class JdbcTransactionRepository implements TransactionRepository {

    private static final String SELECT = """
            select id, customer_id, account_id, pocket_id, ledger_entry_id, ledger_account_id, direction, amount, currency,
                   label, counterparty_name, counterparty_iban_masked, type, category, merchant, booked_at,
                   reference_type, reference_id
            from transactions.transaction_view t where customer_id = :customerId""";

    private final JdbcClient jdbc;

    JdbcTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(Transaction transaction) {
        upsert(transaction, """
                counterparty_name = coalesce(excluded.counterparty_name, t.counterparty_name),
                counterparty_iban_masked = excluded.counterparty_iban_masked,
                merchant = coalesce(excluded.merchant, t.merchant)""");
    }

    @Override
    public void rebuild(Transaction transaction) {
        upsert(transaction, """
                counterparty_name = coalesce(t.counterparty_name, excluded.counterparty_name)""");
    }

    private void upsert(Transaction transaction, String counterparty) {
        jdbc.sql("""
                        insert into transactions.transaction_view as t
                        (id, customer_id, account_id, pocket_id, ledger_entry_id, ledger_account_id, direction, amount,
                         currency, label, counterparty_name, counterparty_iban_masked, type, category, merchant,
                         booked_at, reference_type, reference_id)
                        values (:id, :customerId, :accountId, :pocketId, :entryId, :ledgerAccountId, :direction, :amount,
                                :currency, :label, :counterpartyName, :counterpartyIban, :type, :category, :merchant,
                                :bookedAt, :referenceType, :referenceId)
                        on conflict (ledger_entry_id, ledger_account_id) do update set
                            label = excluded.label,
                            type = excluded.type,
                            """ + counterparty)
                .param("id", transaction.id())
                .param("customerId", transaction.customerId())
                .param("accountId", transaction.accountId())
                .param("pocketId", transaction.pocketId())
                .param("entryId", transaction.ledgerEntryId())
                .param("ledgerAccountId", transaction.ledgerAccountId())
                .param("direction", transaction.direction().name())
                .param("amount", transaction.amount().amount())
                .param("currency", transaction.amount().currency().getCurrencyCode())
                .param("label", transaction.label())
                .param("counterpartyName", transaction.counterpartyName())
                .param("counterpartyIban", transaction.counterpartyIbanMasked())
                .param("type", transaction.type().name())
                .param("category", transaction.category())
                .param("merchant", transaction.merchant())
                .param("bookedAt", utc(transaction.bookedAt()))
                .param("referenceType", transaction.referenceType())
                .param("referenceId", transaction.referenceId())
                .update();
    }

    @Override
    public Optional<Transaction> find(UUID customerId, UUID id) {
        return jdbc.sql(SELECT + " and id = :id").param("customerId", customerId).param("id", id)
                .query(JdbcTransactionRepository::read).optional();
    }

    @Override
    public List<Transaction> search(UUID customerId, TransactionFilter filter, Cursor after, int limit) {
        Query query = new Query(customerId);
        query.and("account_id = :accountId", "accountId", filter.accountId());
        query.and("booked_at >= :from", "from", utc(filter.from()));
        query.and("booked_at < :before", "before", utc(filter.before()));
        query.and("direction = :direction", "direction", filter.direction() == null ? null : filter.direction().name());
        query.and("amount >= :minAmount", "minAmount", filter.minAmount());
        query.and("amount <= :maxAmount", "maxAmount", filter.maxAmount());
        query.and("category = :category", "category", filter.category());
        if (filter.text() != null) {
            // Les mots accordés (« loyers » trouve « loyer »), ou un morceau de mot.
            query.and("""
                    (search_vector @@ plainto_tsquery('french', :text) or search_text like lower(:pattern))""", "text", filter.text());
            query.parameters.put("pattern", "%" + filter.text().replaceAll("([\\\\%_])", "\\\\$1") + "%");
        }
        if (after != null) {
            query.and("(booked_at, id) < (:cursorDate, :cursorId)", "cursorDate", utc(after.bookedAt()));
            query.parameters.put("cursorId", after.id());
        }
        query.parameters.put("limit", limit);
        return jdbc.sql(query.sql + " order by booked_at desc, id desc limit :limit").params(query.parameters)
                .query(JdbcTransactionRepository::read).list();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Transaction read(ResultSet row, int number) throws SQLException {
        return new Transaction(row.getObject("id", UUID.class), row.getObject("customer_id", UUID.class),
                row.getObject("account_id", UUID.class), row.getObject("pocket_id", UUID.class),
                row.getObject("ledger_entry_id", UUID.class), row.getObject("ledger_account_id", UUID.class),
                Direction.valueOf(row.getString("direction")),
                Money.of(row.getString("amount"), row.getString("currency")), row.getString("label"),
                row.getString("counterparty_name"), row.getString("counterparty_iban_masked"),
                TransactionType.valueOf(row.getString("type")), row.getString("category"), row.getString("merchant"),
                row.getObject("booked_at", OffsetDateTime.class).toInstant(), row.getString("reference_type"),
                row.getObject("reference_id", UUID.class));
    }

    /** N'assemble que du SQL écrit ici ; les valeurs du client passent en paramètres. */
    private static final class Query {

        private final StringBuilder sql = new StringBuilder(SELECT);
        private final Map<String, Object> parameters = new HashMap<>();

        Query(UUID customerId) {
            parameters.put("customerId", customerId);
        }

        /** Sans effet si {@code value} est {@code null}. */
        void and(String condition, String name, Object value) {
            if (value != null) {
                sql.append(" and ").append(condition);
                parameters.put(name, value);
            }
        }
    }
}
