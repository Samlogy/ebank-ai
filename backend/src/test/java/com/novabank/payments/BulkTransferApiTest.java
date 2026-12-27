package com.novabank.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.novabank.TestUsers;
import com.novabank.TestcontainersConfiguration;
import com.novabank.payments.application.BulkTransferOrder;
import com.novabank.payments.application.BulkTransferService;
import com.novabank.payments.application.BulkTransferView;
import com.novabank.payments.domain.BulkTransferCheck;
import com.novabank.payments.domain.BulkTransferCheck.Finding;
import com.novabank.payments.domain.BulkTransferException;
import com.novabank.payments.domain.RequestedLine;
import com.novabank.payments.domain.TransferStatus;
import com.novabank.shared.api.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC-006, contrat HTTP seul : le service est simulé. L'exécution est dans {@link BulkTransfersIntegrationTest}. */
@SpringBootTest(properties = "novabank.keycloak.issuer-uri=http://localhost:1/realms/ebank")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BulkTransferApiTest {

    private static final String BULK = "/api/v1/bulk-transfers";
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID ID = UUID.randomUUID();
    private static final Money TEN = Money.of("10", "EUR");
    private static final List<Finding> ERRORS = List.of(
            new Finding("lines[3].iban", "BENEFICIARY_NOT_FOUND", "Inconnu"));

    @Autowired
    MockMvc mvc;

    @MockitoBean
    BulkTransferService service;

    private final String subject = "alice-" + UUID.randomUUID();

    @Test
    void AC1_shouldReturnTheStatusOfTheBulkAndOfEachLine() throws Exception {
        ArgumentCaptor<BulkTransferOrder> order = ArgumentCaptor.captor();
        when(service.create(any(), any(), order.capture(), eq(false))).thenReturn(view(TransferStatus.EXECUTED));
        when(service.get(any(), eq(ID))).thenReturn(view(TransferStatus.EXECUTED));

        create(body(line("fr76 0001", "10.5"), line("FR760002", "1.005"))).andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, BULK + "/" + ID));
        assertThat(order.getValue().toString()).doesNotContain("Voyage", "FR76", "Repas");
        assertThat(order.getValue()).isEqualTo(new BulkTransferOrder(ACCOUNT, "Voyage",
                List.of(new RequestedLine("FR760001", "10.5", "Repas"), new RequestedLine("FR760002", "1.005", "Repas"))));

        mvc.perform(get(BULK + "/" + ID).with(TestUsers.customer(subject))).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED"))
                .andExpect(jsonPath("$.total.amount").value("20.00"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[1].lineNo").value(2))
                .andExpect(jsonPath("$.lines[1].status").value("EXECUTED"))
                .andExpect(jsonPath("$.lines[1].ibanMasked").value("FR76 ***"));
    }

    @Test
    void AC2_shouldListTheErrorsOfEachLine() throws Exception {
        when(service.create(any(), any(), any(), eq(false))).thenThrow(BulkTransferException.invalidLines(ERRORS));
        create(body(line("A", "1"), line("B", "1"))).andExpect(status().isUnprocessableContent())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(jsonPath("$.code").value("INVALID_LINES"))
                .andExpect(jsonPath("$.errors[0].field").value("lines[3].iban"))
                .andExpect(jsonPath("$.errors[0].code").value("BENEFICIARY_NOT_FOUND"));
    }

    @Test
    void AC4_shouldAskForAnOtp() throws Exception {
        when(service.create(any(), any(), any(), eq(false))).thenReturn(view(TransferStatus.PENDING_SCA));
        when(service.confirm(any(), any(), eq(ID), eq(false))).thenReturn(view(TransferStatus.PENDING_SCA));
        when(service.confirm(any(), any(), eq(ID), eq(true))).thenReturn(view(TransferStatus.EXECUTED));

        for (ResultActions response : List.of(create(body(line("A", "1"), line("B", "1"))),
                mvc.perform(post(BULK + "/" + ID + "/confirm").with(TestUsers.customer(subject)).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())))) {
            response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"))
                    .andExpect(jsonPath("$.bulkTransferId").value(ID.toString()))
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("acr_values=\"otp\"")));
        }
        mvc.perform(post(BULK + "/" + ID + "/confirm").with(TestUsers.strongCustomer(subject)).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED"));
    }

    @Test
    void AC5_shouldRequireAnIdempotencyKey() throws Exception {
        mvc.perform(post(BULK).with(TestUsers.customer(subject)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body(line("A", "1"), line("B", "1")))).andExpect(status().isBadRequest());
        mvc.perform(post(BULK + "/" + ID + "/confirm").with(TestUsers.customer(subject)).with(csrf()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void AC8_shouldPreviewTotalFeesWarningsAndErrors() throws Exception {
        when(service.preview(any(), any())).thenReturn(new BulkTransferCheck(TEN, List.of(), ERRORS,
                List.of(new Finding("lines[1].iban", "DUPLICATE_BENEFICIARY", "Même bénéficiaire que la ligne 1"))));
        preview(body(line("A", "1"), line("A", "1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value("10.00")).andExpect(jsonPath("$.fees.amount").value("0.00"))
                .andExpect(jsonPath("$.warnings[0].code").value("DUPLICATE_BENEFICIARY"))
                .andExpect(jsonPath("$.errors[0].field").value("lines[3].iban"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 51})
    void AC1_shouldRefuseTooFewOrTooManyLines(int count) throws Exception {
        String body = body(IntStream.range(0, count).mapToObj(i -> line("A", "1")).toArray(String[]::new));
        create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        preview(body).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"iban\":\"A\"}", "{\"iban\":\"A\",\"amount\":{\"amount\":\"1\"}}",
            "{\"iban\":\"A\",\"amount\":{\"amount\":\"1\",\"currency\":\"USD\"}}",
            "{\"iban\":\"A\",\"amount\":{\"amount\":\"1\",\"currency\":\"EUR\"},\"label\":\"\\u0000\"}"})
    void AC2_shouldRefuseAMalformedLine(String line) throws Exception {
        create(body(line("A", "1"), line)).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void shouldPublishTheContractOfTheSpec() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['" + BULK + "'].post.parameters[?(@.name=='Idempotency-Key')].required")
                        .value(true))
                .andExpect(jsonPath("$.paths['" + BULK + "'].post.responses.keys()")
                        .value(hasItems("201", "400", "401", "404", "422")))
                .andExpect(jsonPath("$.components.schemas.CreateBulkTransferRequest.properties.lines.maxItems").value(50))
                .andExpect(jsonPath("$.paths['" + BULK + "/preview'].post").exists())
                .andExpect(jsonPath("$.paths['" + BULK + "/{bulkTransferId}'].get").exists())
                .andExpect(jsonPath("$.paths['" + BULK + "/{bulkTransferId}/confirm'].post").exists());
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post(BULK).with(TestUsers.customer(subject)).with(csrf())
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions preview(String body) throws Exception {
        return mvc.perform(post(BULK + "/preview").with(TestUsers.customer(subject)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(String... lines) {
        return "{\"sourceAccountId\":\"%s\",\"label\":\" Voyage \",\"lines\":[%s]}".formatted(ACCOUNT,
                List.of(lines).stream().collect(Collectors.joining(",")));
    }

    private static String line(String iban, String amount) {
        return "{\"iban\":\"%s\",\"amount\":{\"amount\":\"%s\",\"currency\":\"EUR\"},\"label\":\"Repas\"}"
                .formatted(iban, amount);
    }

    private static BulkTransferView view(TransferStatus status) {
        return new BulkTransferView(ID, status, Money.of("20", "EUR"), "Voyage", null, Instant.now(), null,
                IntStream.of(1, 2).mapToObj(no -> new BulkTransferView.Line(no, "FR76 ***", TEN, "Repas", status, null))
                        .toList());
    }
}
