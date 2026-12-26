package com.novabank.transactions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.novabank.shared.api.BusinessException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TransactionFilterTest {

    @ParameterizedTest
    @CsvSource({"2026-03-02,2026-03-01", "2024-03-01,2026-03-02", "+999999999-12-31,", ",+999999999-12-31", "2020-01-01,"})
    void AC4_shouldRefuseReversedOrTooLongPeriod(LocalDate from, LocalDate to) {
        assertCode("INVALID_PERIOD", () -> period(from, to));
    }

    @ParameterizedTest
    @CsvSource({"2026-03-01,2026-03-01", "2024-03-01,2026-03-01", ",2020-01-01", ","})
    void AC4_shouldAcceptUpToTwentyFourMonths(LocalDate from, LocalDate to) {
        assertThatCode(() -> period(from, to)).doesNotThrowAnyException();
    }

    @Test
    void AC3_shouldCoverWholeFrenchDaysIncludingTheLastOne() {
        // Passage à l'heure d'été le 29 mars 2026 : ce jour dure 23 heures.
        TransactionFilter filter = period(LocalDate.parse("2026-03-29"), LocalDate.parse("2026-03-29"));
        assertThat(filter.from()).isEqualTo("2026-03-28T23:00:00Z");
        assertThat(filter.before()).isEqualTo("2026-03-29T22:00:00Z");
    }

    @Test
    void shouldRefuseReversedAmounts() {
        assertCode("INVALID_AMOUNT_RANGE", () -> TransactionFilter.of(null, null, null, null,
                new BigDecimal("10.01"), new BigDecimal("10"), null, null));
    }

    @Test
    void AC2_shouldKeepTheCursorExact() {
        Cursor cursor = new Cursor(Instant.parse("2026-03-01T10:20:30.123456Z"), UUID.randomUUID());
        assertThat(cursor.encode()).matches("[A-Za-z0-9_-]+");
        assertThat(Cursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "2026-03-01T10:20:30Z", "2026-03-01T10:20:30Z|abc",
            "+1000000000-12-31T00:00:00Z|7f3b1a52-6b0c-4b1f-9a55-0d8f5b0a3c11"})
    void AC2_shouldRefuseForgedCursor(String content) {
        String encoded = Base64.getUrlEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8));
        assertCode("INVALID_CURSOR", () -> Cursor.decode(encoded));
        assertCode("INVALID_CURSOR", () -> Cursor.decode("é!"));
    }

    private static TransactionFilter period(LocalDate from, LocalDate to) {
        return TransactionFilter.of(null, from, to, null, null, null, null, null);
    }

    private static void assertCode(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(BusinessException.class,
                refused -> assertThat(refused.code()).isEqualTo(code));
    }
}
