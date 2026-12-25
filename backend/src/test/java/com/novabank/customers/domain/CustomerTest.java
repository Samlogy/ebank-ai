package com.novabank.customers.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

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

    @ParameterizedTest
    @EnumSource(value = CustomerStatus.class, names = {"SUSPENDED", "CLOSED"})
    void shouldRefuseToUpdateAnInactiveCustomer(CustomerStatus status) {
        ReflectionTestUtils.setField(customer, "status", status);
        assertThatThrownBy(() -> customer.updateContact("+33612345678", null))
                .isInstanceOf(CustomerNotActiveException.class);
        assertThat(customer.phone()).isNull();
    }

    @Test
    void shouldFallBackToUsernameWhenTheNameIsUnknown() {
        assertThat(customer.displayName()).isEqualTo("Alice Martin");
        assertThat(Customer.register("id", "alice", null, null, "Martin").displayName()).isEqualTo("Martin");
        assertThat(Customer.register("id", "alice", null, null, null).displayName()).isEqualTo("alice");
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
