package com.novabank.customers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.novabank.TestcontainersConfiguration;
import com.novabank.customers.api.events.CustomerProfileUpdated;
import com.novabank.customers.api.events.CustomerRegistered;
import com.novabank.customers.application.CustomerProfileService;
import com.novabank.customers.domain.Customer;
import com.novabank.customers.domain.CustomerRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import({TestcontainersConfiguration.class, CustomerProfileIntegrationTest.EventRecorder.class})
class CustomerProfileIntegrationTest {

    private static final String ME = "/api/v1/customers/me";
    private static final String CONTACT = """
            {"phone":"+33612345678",
             "address":{"line1":"1 rue de la Paix","postalCode":"75002","city":"Paris","country":"FR"}}""";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EventRecorder events;

    @Autowired
    CustomerRepository customers;

    @Autowired
    CustomerProfileService profiles;

    @Autowired
    TransactionTemplate transactions;

    /** Un sujet neuf par test : la base est partagée et l'audit ne s'efface pas. */
    private final String subject = "sub-" + UUID.randomUUID();

    @BeforeEach
    void clearEvents() {
        events.registered.clear();
        events.updated.clear();
    }

    @Test
    void AC1_shouldCreateActiveCustomerFromTokenOnFirstApiCall() throws Exception {
        mvc.perform(get("/api/v1/me").with(alice())).andExpect(status().isOk());

        assertThat(customerRow()).containsEntry("username", "alice").containsEntry("email", "alice@example.test")
                .containsEntry("first_name", "Alice").containsEntry("last_name", "Martin")
                .containsEntry("status", "ACTIVE").containsEntry("kyc_status", "NOT_STARTED");
        assertThat(events.registered).singleElement()
                .satisfies(event -> assertThat(event.customerId()).isEqualTo(customerId()));
    }

    @Test
    void AC1_shouldRegisterOnlyOnceWithTenConcurrentRequests() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            List<Future<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                calls.add(executor.submit(() -> {
                    start.await();
                    return mvc.perform(get(ME).with(alice())).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            for (Future<Integer> call : calls) {
                assertThat(call.get()).isEqualTo(200);
            }
        }
        assertThat(jdbc.sql("select count(*) from customers.customer where keycloak_id = ?").param(subject)
                .query(Integer.class).single()).isOne();
        assertThat(events.registered).hasSize(1);
        assertThat(auditedTypes(1)).containsExactly("CustomerRegistered");
    }

    @Test
    void AC1_shouldNotRegisterAdvisorAsCustomer() throws Exception {
        mvc.perform(get("/api/v1/me").with(user("ROLE_ADVISOR"))).andExpect(status().isOk());
        mvc.perform(get(ME).with(user("ROLE_ADVISOR"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        assertThat(events.registered).isEmpty();
    }

    @Test
    void AC2_shouldReturnFullProfile() throws Exception {
        update(CONTACT).andExpect(status().isOk());
        mvc.perform(get(ME).with(alice())).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$.id").value(customerId().toString()))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.email").value("alice@example.test"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.lastName").value("Martin"))
                .andExpect(jsonPath("$.phone").value("+33612345678"))
                .andExpect(jsonPath("$.address.city").value("Paris"))
                .andExpect(jsonPath("$.address.country").value("FR"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.kycStatus").value("NOT_STARTED"))
                .andExpect(jsonPath("$.createdAt").value(containsString("Z")));
    }

    @Test
    void AC2_shouldRequireAuthentication() throws Exception {
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
        mvc.perform(patch(ME).with(alice()).contentType(MediaType.APPLICATION_JSON).content(CONTACT))
                .andExpect(status().isForbidden());
    }

    @Test
    void AC3_shouldUpdateProfileAndPublishChangedFieldNamesOnly() throws Exception {
        update(CONTACT).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+33612345678"))
                .andExpect(jsonPath("$.address.line1").value("1 rue de la Paix"));

        assertThat(events.updated).singleElement().satisfies(event -> {
            assertThat(event.customerId()).isEqualTo(customerId());
            assertThat(event.changedFields()).containsExactly("phone", "address");
        });
        assertThat(auditedTypes(2)).containsExactlyInAnyOrder("CustomerRegistered", "CustomerProfileUpdated");
        assertThat(jdbc.sql("select payload::text from audit.audit_event where actor_id = ?").param(customerId())
                .query(String.class).list()).noneMatch(payload -> payload.contains("612345678")
                        || payload.contains("Paix") || payload.contains("alice"));
    }

    @Test
    void AC3_shouldKeepAbsentFieldsAndStaySilentWhenNothingChanges() throws Exception {
        update(CONTACT).andExpect(status().isOk());
        events.updated.clear();
        update("{}").andExpect(status().isOk()).andExpect(jsonPath("$.phone").value("+33612345678"));
        update(CONTACT).andExpect(status().isOk());
        assertThat(events.updated).isEmpty();
    }

    @Test
    void AC4_shouldDetailEachInvalidField() throws Exception {
        update("""
                {"phone":"06abc","address":{"line1":"","postalCode":"75002","city":"Paris","country":"France"}}""")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("phone", "address.line1", "address.country")))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void AC4_shouldRefuseControlCharacters() throws Exception {
        update("""
                {"address":{"line1":"1 rue\\u0000","postalCode":"75002","city":"Paris","country":"FR"}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("address.line1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"email", "keycloakId", "status", "id"})
    void AC5_shouldRefuseReadOnlyFields(String field) throws Exception {
        update("{\"phone\":\"+33612345678\",\"" + field + "\":\"CLOSED\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FIELD_NOT_EDITABLE"))
                .andExpect(jsonPath("$.detail").value(containsString(field)));
        assertThat(customerRow()).containsEntry("phone", null).containsEntry("email", "alice@example.test")
                .containsEntry("status", "ACTIVE").containsEntry("keycloak_id", subject);
    }

    @Test
    void AC6_shouldNotAcceptAnyCustomerIdentifier() throws Exception {
        String openApi = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.UpdateProfileRequest.properties.keys()",
                        containsInAnyOrder("phone", "address")))
                .andExpect(jsonPath("$.components.schemas.Address").exists())
                .andReturn().getResponse().getContentAsString();
        Map<String, Object> paths = JsonPath.read(openApi, "$.paths");

        assertThat(paths).containsKey(ME);
        assertThat(paths.entrySet()).filteredOn(path -> path.getKey().contains("/customers")).allSatisfy(path -> {
            assertThat(path.getKey()).doesNotContain("{");
            assertThat(path.getValue().toString()).doesNotContain("parameters");
        });
    }

    @Test
    void AC6_shouldIsolateCustomers() throws Exception {
        update(CONTACT).andExpect(status().isOk());
        mvc.perform(get(ME).param("id", customerId().toString()).with(user("ROLE_CUSTOMER", "sub-" + UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(not(customerId().toString())))
                .andExpect(jsonPath("$.phone").isEmpty());

        mvc.perform(patch(ME).param("id", customerId().toString()).with(csrf())
                        .with(user("ROLE_CUSTOMER", "sub-" + UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"+33799999999\"}"))
                .andExpect(status().isOk());
        assertThat(customerRow()).containsEntry("phone", "+33612345678");
    }

    @Test
    void shouldAnswerConflictInsteadOfOverwritingAConcurrentUpdate() throws Exception {
        mvc.perform(get(ME).with(alice())).andExpect(status().isOk());

        assertThatThrownBy(() -> transactions.executeWithoutResult(transaction -> {
            Customer stale = customers.findByKeycloakId(subject).orElseThrow();
            // Autre thread, donc autre transaction, validée avant celle-ci.
            CompletableFuture.supplyAsync(() -> profiles.updateContact(stale.id(), "+33612345678", null)).join();
            stale.updateContact("+33700000000", null);
        })).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(customerRow()).containsEntry("phone", "+33612345678");
    }

    @Test
    void AC7_shouldNeverLogPersonalData(CapturedOutput output) throws Exception {
        update(CONTACT).andExpect(status().isOk());
        update(CONTACT.replace("+33612345678", "0612345678")).andExpect(status().isBadRequest());
        auditedTypes(2);
        assertThat(output).contains(customerId().toString()).contains("a***@example.test")
                .doesNotContain("alice@example.test", "612345678", "rue de la Paix", "75002", "Martin");
    }

    @Test
    void AC7_shouldHideRowValuesInDatabaseErrors() {
        assertThatThrownBy(() -> jdbc.sql("""
                insert into customers.customer (id, keycloak_id, username, email, status, kyc_status,
                    created_at, updated_at, version)
                values (gen_random_uuid(), 'x', 'x', ?, 'BAD', 'NOT_STARTED', now(), now(), 0)""")
                .param("secret@example.test").update()).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageNotContaining("secret@example.test");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUSPENDED", "CLOSED"})
    void shouldOnlyLetInactiveCustomerReadOwnProfile(String status) throws Exception {
        mvc.perform(get(ME).with(alice())).andExpect(status().isOk());
        jdbc.sql("update customers.customer set status = ? where keycloak_id = ?").params(status, subject).update();

        mvc.perform(get(ME).with(alice())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(status));
        mvc.perform(get("/api/v1/me").with(alice())).andExpect(status().isOk());
        update(CONTACT).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CUSTOMER_NOT_ACTIVE"));
        mvc.perform(get("/api/v1/accounts").with(alice())).andExpect(status().isForbidden());
    }

    private ResultActions update(String body) throws Exception {
        return mvc.perform(patch(ME).with(alice()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private RequestPostProcessor alice() {
        return user("ROLE_CUSTOMER");
    }

    private RequestPostProcessor user(String role) {
        return user(role, subject);
    }

    private static RequestPostProcessor user(String role, String subject) {
        return oidcLogin().idToken(token -> token.subject(subject).claim("preferred_username", "alice")
                        .claim("email", "alice@example.test").claim("given_name", "Alice").claim("family_name", "Martin"))
                .authorities(new SimpleGrantedAuthority(role));
    }

    private Map<String, Object> customerRow() {
        return jdbc.sql("select * from customers.customer where keycloak_id = ?").param(subject).query().singleRow();
    }

    private UUID customerId() {
        return (UUID) customerRow().get("id");
    }

    /** Le listener d'audit est asynchrone. */
    private List<String> auditedTypes(int expected) {
        UUID id = customerId();
        return await().atMost(Duration.ofSeconds(5)).until(
                () -> jdbc.sql("select type from audit.audit_event where actor_id = ? and type like 'Customer%'").param(id)
                        .query(String.class).list(),
                types -> types.size() >= expected);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class EventRecorder {

        final Queue<CustomerRegistered> registered = new ConcurrentLinkedQueue<>();
        final Queue<CustomerProfileUpdated> updated = new ConcurrentLinkedQueue<>();

        @EventListener
        void on(CustomerRegistered event) {
            registered.add(event);
        }

        @EventListener
        void on(CustomerProfileUpdated event) {
            updated.add(event);
        }
    }
}
