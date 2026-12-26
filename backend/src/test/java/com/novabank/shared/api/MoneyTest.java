package com.novabank.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyTest {

    @Test
    void shouldAddAndSubtractSameCurrency() {
        assertThat(Money.of("10.10", "EUR").add(Money.of("0.20", "EUR"))).isEqualTo(Money.of("10.30", "EUR"));
        assertThat(Money.of("10.00", "EUR").subtract(Money.of("12.50", "EUR"))).isEqualTo(Money.of("-2.50", "EUR"));
    }

    @Test
    void shouldRejectDifferentCurrencies() {
        Money euros = Money.of("1", "EUR");
        Money dollars = Money.of("1", "USD");
        assertThatThrownBy(() -> euros.add(dollars)).isInstanceOf(CurrencyMismatchException.class);
        assertThatThrownBy(() -> euros.subtract(dollars)).isInstanceOf(CurrencyMismatchException.class);
    }

    @ParameterizedTest
    @CsvSource({"0.125,0.12", "0.135,0.14", "2.5,2.50", "-0.125,-0.12", "1.0051,1.01"})
    void shouldRoundHalfEvenToScaleTwo(String input, String expected) {
        assertThat(Money.of(input, "EUR").amount()).isEqualTo(new BigDecimal(expected));
    }

    @Test
    void shouldBeEqualWhateverTheInputScale() {
        assertThat(Money.of("5", "EUR")).isEqualTo(Money.of("5.0000", "EUR"));
    }

    @Test
    void shouldNegate() {
        assertThat(Money.of("5.10", "EUR").negate()).isEqualTo(Money.of("-5.10", "EUR"));
    }

    @Test
    void shouldRejectNulls() {
        assertThatNullPointerException().isThrownBy(() -> new Money(null, null));
    }
}
