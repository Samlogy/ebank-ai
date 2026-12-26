package com.novabank.ledger.infrastructure;

import com.novabank.ledger.api.JournalEntryType;
import com.novabank.ledger.api.LedgerHistory;
import com.novabank.ledger.api.PostingLine;
import com.novabank.ledger.api.events.LedgerEntryPosted;
import com.novabank.shared.api.Money;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class JdbcLedgerHistory implements LedgerHistory {

    private static final UUID LOWEST_ID = new UUID(0, 0);

    private final JdbcClient jdbc;

    JdbcLedgerHistory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntryPosted> entriesAfter(UUID after, int limit) {
        Map<UUID, List<PostingLine>> postings = new HashMap<>();
        List<LedgerEntryPosted> entries = jdbc.sql("""
                        select id, type, reversal_of, reference_type, reference_id, description, occurred_at
                        from ledger.journal_entry where id > ? order by id limit ?""")
                .params(after == null ? LOWEST_ID : after, limit)
                .query((row, n) -> entry(row, postings)).list();
        if (!entries.isEmpty()) {
            jdbc.sql("""
                            select journal_entry_id, ledger_account_id, amount, currency from ledger.posting
                            where journal_entry_id in (:ids)""")
                    .param("ids", postings.keySet())
                    .query(row -> {
                        postings.get(row.getObject("journal_entry_id", UUID.class)).add(new PostingLine(
                                row.getObject("ledger_account_id", UUID.class),
                                Money.of(row.getString("amount"), row.getString("currency"))));
                    });
        }
        return entries;
    }

    /** Les postings, lus ensuite, complètent la liste déjà donnée à l'écriture. */
    private static LedgerEntryPosted entry(ResultSet row, Map<UUID, List<PostingLine>> postings) throws SQLException {
        UUID id = row.getObject("id", UUID.class);
        List<PostingLine> lines = new ArrayList<>();
        postings.put(id, lines);
        return new LedgerEntryPosted(id, JournalEntryType.valueOf(row.getString("type")),
                row.getObject("reversal_of", UUID.class), row.getString("reference_type"),
                row.getObject("reference_id", UUID.class), row.getString("description"), lines, Map.of(),
                row.getObject("occurred_at", OffsetDateTime.class).toInstant());
    }
}
