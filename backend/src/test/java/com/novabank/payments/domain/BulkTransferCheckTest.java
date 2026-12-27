package com.novabank.payments.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.novabank.payments.domain.BulkTransferCheck.Finding;
import com.novabank.payments.domain.BulkTransferCheck.Line;
import com.novabank.shared.api.Money;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BulkTransferCheckTest {

    private static final UUID SOURCE = UUID.randomUUID();
    private static final Beneficiary BOB = new Beneficiary(UUID.randomUUID(), false, true, "FR76 BOB");
    private static final Beneficiary FROZEN = new Beneficiary(UUID.randomUUID(), false, false, "FR76 FROZEN");
    private static final Beneficiary OWN = new Beneficiary(UUID.randomUUID(), true, true, "FR76 OWN");
    private static final Map<String, Beneficiary> KNOWN = Map.of("BOB", BOB, "FROZEN", FROZEN, "OWN", OWN,
            "SELF", new Beneficiary(SOURCE, true, true, "FR76 SELF"),
            "OWNFROZEN", new Beneficiary(UUID.randomUUID(), true, false, "FR76 OWNFROZEN"));

    @Test
    void AC1_shouldPrepareEveryLineAndTheTotal() {
        // Un compte du client est permis. Le blocage du compte d'un tiers ne doit pas se voir.
        BulkTransferCheck check = check(line("b ob", "10.5"), line("OWN", "20"), line("FROZEN", "0.01"));
        assertThat(check.isValid()).isTrue();
        assertThat(check.warnings()).isEmpty();
        assertThat(check.total()).isEqualTo(eur("30.51"));
        assertThat(check.lines()).containsExactly(new Line(BOB.ledgerAccountId(), "FR76 BOB", eur("10.50"), "Repas"),
                new Line(OWN.ledgerAccountId(), "FR76 OWN", eur("20"), "Repas"),
                new Line(FROZEN.ledgerAccountId(), "FR76 FROZEN", eur("0.01"), "Repas"));
    }

    @Test
    void AC2_shouldReportEveryErrorOfEveryLine() {
        BulkTransferCheck check = check(line("BOB", "10"), line("SELF", "1"), line("OWNFROZEN", "1"),
                line("UNKNOWN", "-5"));
        assertThat(check.isValid()).isFalse();
        assertThat(check.errors()).extracting(Finding::field, Finding::code).containsExactly(
                tuple("lines[1].iban", "SAME_ACCOUNT"),
                tuple("lines[2].iban", "ACCOUNT_NOT_ACTIVE"),
                tuple("lines[3].iban", "BENEFICIARY_NOT_FOUND"),
                tuple("lines[3].amount", "INVALID_AMOUNT"));
        assertThat(check.errors()).noneMatch(error -> error.message().contains("UNKNOWN"));
        assertThat(check.total()).isEqualTo(eur("12"));
    }

    @ParameterizedTest
    @CsvSource({"0,INVALID_AMOUNT", "0.00,INVALID_AMOUNT", "-1,INVALID_AMOUNT", "'',INVALID_AMOUNT", "abc,INVALID_AMOUNT",
            "1e3,INVALID_AMOUNT", "'1,5',INVALID_AMOUNT", "12345678901234,INVALID_AMOUNT",
            "1.005,TOO_MANY_DECIMALS", "1.000,TOO_MANY_DECIMALS", "0.001,TOO_MANY_DECIMALS"})
    void AC2_shouldRefuseAnInvalidAmountWithoutRounding(String amount, String code) {
        BulkTransferCheck check = check(line("BOB", amount), line("OWN", "1"));
        assertThat(check.errors()).singleElement().satisfies(error -> {
            assertThat(error.field()).isEqualTo("lines[0].amount");
            assertThat(error.code()).isEqualTo(code);
        });
        assertThat(check.total()).isEqualTo(eur("1"));
    }

    @Test
    void AC7_shouldWarnAboutARepeatedBeneficiaryWithoutRefusingIt() {
        BulkTransferCheck check = check(line("OWN", "1"), line("BOB", "1"), line("BOB", "2"), line("bob", "3"));
        assertThat(check.isValid()).isTrue();
        assertThat(check.lines()).hasSize(4);
        assertThat(check.warnings()).containsExactly(
                new Finding("lines[2].iban", "DUPLICATE_BENEFICIARY", "Même bénéficiaire que la ligne 2"),
                new Finding("lines[3].iban", "DUPLICATE_BENEFICIARY", "Même bénéficiaire que la ligne 2"));
    }

    @Test
    void shouldNotPrintTheIbanNorTheLabel() {
        assertThat(line("BOB", "1").toString()).doesNotContain("BOB", "Repas");
    }

    private static BulkTransferCheck check(RequestedLine... lines) {
        return BulkTransferCheck.of(SOURCE, List.of(lines), KNOWN);
    }

    private static RequestedLine line(String iban, String amount) {
        return new RequestedLine(iban, amount, " Repas ");
    }

    private static Money eur(String amount) {
        return Money.of(amount, "EUR");
    }
}
