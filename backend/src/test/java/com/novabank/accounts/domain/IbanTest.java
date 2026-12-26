package com.novabank.accounts.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.math.BigInteger;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class IbanTest {

    /** Exemple officiel français : clé RIB 89, clé IBAN 76. */
    @Test
    void AC1_shouldComputeBothKeysOfAKnownIban() {
        assertThat(Iban.french("30006", "00001", 12345678901L).value()).isEqualTo("FR7630006000011234567890189");
    }

    /** Vérification indépendante du code testé : IBAN (ISO 7064) et RIB complet sont divisibles comme attendu par 97. */
    @ParameterizedTest
    @ValueSource(longs = {1, 2, 97, 98, 12345678901L, 99999999999L})
    void AC1_shouldGenerateIbanWithValidKeys(long accountNumber) {
        String iban = Iban.french("99999", "00001", accountNumber).value();

        assertThat(iban).matches("FR\\d{25}");
        // F = 15, R = 27
        assertThat(mod97(iban.substring(4) + "1527" + iban.substring(2, 4))).isEqualTo(1);
        assertThat(mod97(iban.substring(4))).isZero();
    }

    private static int mod97(String digits) {
        return new BigInteger(digits).mod(BigInteger.valueOf(97)).intValue();
    }

    /** Le deuxième contient une lettre (compte postal). */
    @ParameterizedTest
    @ValueSource(strings = {"FR7630006000011234567890189", "FR1420041010050500013M02606"})
    void shouldAcceptKnownIban(String value) {
        assertThat(new Iban(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @CsvSource({"FR7730006000011234567890189", "FR7630006000011234567890188", "DE89370400440532013000", "''",
            "FR76 3000 6000 0112 3456 7890 189"})
    void shouldRefuseInvalidIbanWithoutRevealingIt(String value) {
        assertThatIllegalArgumentException().isThrownBy(() -> new Iban(value)).withMessage("IBAN invalide");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 100_000_000_000L})
    void shouldRefuseAccountNumberOutOfRange(long accountNumber) {
        assertThatIllegalArgumentException().isThrownBy(() -> Iban.french("99999", "00001", accountNumber));
    }

    /** Des numéros qui se suivent resteraient tous très petits : un IBAN masqué suffirait à les retrouver. */
    @Test
    void shouldDrawAccountNumbersFromTheWholeRange() {
        List<Long> numbers = Stream.generate(() -> Iban.random("99999", "00001").value())
                .limit(200).map(iban -> Long.valueOf(iban.substring(14, 25))).toList();
        assertThat(numbers).doesNotHaveDuplicates()
                .anyMatch(number -> number < 50_000_000_000L).anyMatch(number -> number > 50_000_000_000L);
    }

    @Test
    void AC5_shouldMaskAllButCountryKeyAndLastFourCharacters() {
        Iban iban = new Iban("FR7630006000011234567890189");
        assertThat(iban.masked()).isEqualTo("FR76 **** **** **** **** ***0 189");
        assertThat(iban).hasToString(iban.masked());
    }
}
