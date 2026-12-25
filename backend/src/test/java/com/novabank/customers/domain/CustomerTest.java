package com.novabank.customers.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CustomerTest {

    private static final Address PARIS = new Address("1 rue de la Paix", null, "75002", "Paris", "FR");

    private final Customer customer = Customer.register("alice-id", "alice", "alice@example.test", "Alice", "Martin");

    @Test
    void AC1_shouldStartActiveWithoutKyc() {
        assertThat(customer.isActive()).isTrue();
        assertThat(customer.kycStatus()).isEqualTo(KycStatus.NOT_STARTED);
        assertThat(customer.id()).isNotNull();
    }

    @Test
    void AC3_shouldListOnlyFieldsThatReallyChanged() {
        assertThat(customer.updateContact("+33612345678", PARIS)).containsExactly("phone", "address");
        assertThat(customer.updateContact("+33612345678", PARIS)).isEmpty();
        assertThat(customer.updateContact("+33700000000", null)).containsExactly("phone");
        assertThat(customer.address()).isEqualTo(PARIS);
    }

    @Test
    void shouldTreatBlankSecondLineAsAbsent() {
        assertThat(new Address("1 rue de la Paix", " ", "75002", "Paris", "FR")).isEqualTo(PARIS);
    }

    @Test
    void AC7_shouldNotExposePersonalDataInToString() {
        customer.updateContact("+33612345678", PARIS);
        assertThat(customer + " " + PARIS)
                .doesNotContain("alice", "Martin", "612345678", "Paix", "75002", "Paris");
    }
}
