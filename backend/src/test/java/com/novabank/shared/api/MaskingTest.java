package com.novabank.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MaskingTest {

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "alice@example.test, a***@example.test",
            "a@example.test, ***@example.test",
            "pas-un-email, ***",
            "@example.test, ***",
            "'', ***",
            "null, null"})
    void AC7_shouldMaskEmail(String email, String expected) {
        assertThat(Masking.email(email)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "+33612345678, *** 78",
            "+1234567, ***",
            "'', ***",
            "null, null"})
    void AC7_shouldMaskPhone(String phone, String expected) {
        assertThat(Masking.phone(phone)).isEqualTo(expected);
    }
}
