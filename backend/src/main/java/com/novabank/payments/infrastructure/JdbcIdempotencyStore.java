package com.novabank.payments.infrastructure;

import com.novabank.payments.domain.IdempotencyStore;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIdempotencyStore implements IdempotencyStore {

    private final JdbcClient jdbc;

    JdbcIdempotencyStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Response> find(UUID customerId, UUID key) {
        return jdbc.sql("""
                        select request_hash, response_status, response_body::text from payments.idempotency_key
                        where customer_id = ? and key = ?""")
                .params(customerId, key)
                .query((row, n) -> new Response(row.getString(1), row.getInt(2), row.getString(3))).optional();
    }

    @Override
    public void save(UUID customerId, UUID key, Response response) {
        jdbc.sql("""
                        insert into payments.idempotency_key
                        (customer_id, key, request_hash, response_status, response_body, created_at)
                        values (?, ?, ?, ?, ?::jsonb, now())""")
                .params(customerId, key, response.requestHash(), response.status(), response.body()).update();
    }

    @Override
    public int deleteCreatedBefore(Instant limit) {
        return jdbc.sql("delete from payments.idempotency_key where created_at < ?")
                .param(limit.atOffset(ZoneOffset.UTC)).update();
    }
}
