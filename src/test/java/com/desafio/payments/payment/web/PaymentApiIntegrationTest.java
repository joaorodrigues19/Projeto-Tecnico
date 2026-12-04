package com.desafio.payments.payment.web;

import com.desafio.payments.gateway.GatewayClient;
import com.desafio.payments.gateway.GatewayException;
import com.desafio.payments.gateway.dto.GatewayPaymentRequest;
import com.desafio.payments.gateway.dto.GatewayPaymentResponse;
import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.repository.PaymentRepository;
import com.desafio.payments.webhook.ProcessedWebhookEventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentApiIntegrationTest {

    private static final String API_KEY = "test-api-key";
    private static final String BASE = "/api/v1/payments";

    private static final String VALID_PIX = """
            {
              "amount": 149.90,
              "method": "PIX",
              "description": "Curso online de Java",
              "customer": { "name": "Maria Silva", "email": "Maria.Silva@Example.com" },
              "orderReference": "PEDIDO-1001",
              "simulatedStatus": "APPROVED"
            }""";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ProcessedWebhookEventRepository eventRepository;

    @MockitoBean
    private GatewayClient gatewayClient;

    private TransactionTemplate tx;

    @Autowired
    void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
    }

    @BeforeEach
    void cleanDatabase() {
        eventRepository.deleteAll();
        paymentRepository.deleteAll();
    }

    private static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder builder) {
        return builder.header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON);
    }

    private void gatewayReturns(String gatewayId, String status) {
        when(gatewayClient.createPayment(any()))
                .thenReturn(new GatewayPaymentResponse(gatewayId, status, "000201PIXCODE", "staging", true));
    }

    private JsonNode createPayment(String body) throws Exception {
        MvcResult result = mvc.perform(authed(post(BASE)).content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void createsApprovedPixPayment() throws Exception {
        gatewayReturns("payments_aaa", "approved");

        mvc.perform(authed(post(BASE)).content(VALID_PIX))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString(BASE + "/")))
                .andExpect(jsonPath("$.id", notNullValue()))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.gatewayPaymentId").value("payments_aaa"))
                .andExpect(jsonPath("$.amount").value(149.90))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.pixCode").value("000201PIXCODE"))
                .andExpect(jsonPath("$.customer.email").value("maria.silva@example.com"));

        ArgumentCaptor<GatewayPaymentRequest> captor = ArgumentCaptor.forClass(GatewayPaymentRequest.class);
        verify(gatewayClient).createPayment(captor.capture());
        assertThat(captor.getValue().method()).isEqualTo("pix");
        assertThat(captor.getValue().status()).isEqualTo("approved");
        assertThat(captor.getValue().metadata()).containsEntry("order_reference", "PEDIDO-1001");
    }

    @Test
    void createsPendingPaymentWhenGatewayReturnsPending() throws Exception {
        gatewayReturns("payments_bbb", "pending");

        JsonNode created = createPayment(VALID_PIX.replace("\"simulatedStatus\": \"APPROVED\"", "\"simulatedStatus\": null"));

        assertThat(created.get("status").asText()).isEqualTo("PENDING");
    }

    @Test
    void rejectsInvalidPayload() throws Exception {
        String invalid = """
                {
                  "amount": 0,
                  "currency": "USD",
                  "method": "PIX",
                  "customer": { "name": "", "email": "nao-e-email" }
                }""";

        mvc.perform(authed(post(BASE)).content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Dados inválidos"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("amount", "currency", "customer.email", "customer.name")));

        verify(gatewayClient, never()).createPayment(any());
    }

    @Test
    void rejectsAmountWithMoreThanTwoDecimals() throws Exception {
        mvc.perform(authed(post(BASE)).content(VALID_PIX.replace("149.90", "10.999")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("amount"));
    }

    @Test
    void rejectsUnknownPaymentMethod() throws Exception {
        mvc.perform(authed(post(BASE)).content(VALID_PIX.replace("\"PIX\"", "\"BITCOIN\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("method"));
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        mvc.perform(authed(post(BASE)).content("{ amount: "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Corpo inválido"));
    }

    @Test
    void requiresApiKey() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(VALID_PIX))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Não autenticado"));

        mvc.perform(get(BASE).header("X-API-Key", "chave-errada"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sameIdempotencyKeyReturnsSamePaymentWithoutChargingTwice() throws Exception {
        gatewayReturns("payments_ccc", "approved");
        String key = UUID.randomUUID().toString();

        MvcResult first = mvc.perform(authed(post(BASE)).header("Idempotency-Key", key).content(VALID_PIX))
                .andExpect(status().isCreated())
                .andReturn();
        String firstId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText();

        mvc.perform(authed(post(BASE)).header("Idempotency-Key", key).content(VALID_PIX))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value(firstId));

        verify(gatewayClient, times(1)).createPayment(any());
        assertThat(paymentRepository.count()).isEqualTo(1);
    }

    @Test
    void sameIdempotencyKeyWithDifferentBodyIsConflict() throws Exception {
        gatewayReturns("payments_ddd", "approved");
        String key = UUID.randomUUID().toString();

        mvc.perform(authed(post(BASE)).header("Idempotency-Key", key).content(VALID_PIX))
                .andExpect(status().isCreated());

        mvc.perform(authed(post(BASE)).header("Idempotency-Key", key).content(VALID_PIX.replace("149.90", "99.90")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflito de idempotência"));
    }

    @Test
    void rejectsShortIdempotencyKey() throws Exception {
        mvc.perform(authed(post(BASE)).header("Idempotency-Key", "abc").content(VALID_PIX))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
    }

    @Test
    void gatewayUnavailableMarksPaymentFailedAndReturns503() throws Exception {
        when(gatewayClient.createPayment(any()))
                .thenThrow(new GatewayException(GatewayException.Kind.UNAVAILABLE, "Gateway indisponível", (Integer) null));

        MvcResult result = mvc.perform(authed(post(BASE)).content(VALID_PIX))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.gatewayError").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.retryable").value(true))
                .andReturn();

        UUID id = UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("paymentId").asText());
        assertThat(paymentRepository.findById(id)).get()
                .satisfies(p -> {
                    assertThat(p.getStatus()).isEqualTo(PaymentStatus.FAILED);
                    assertThat(p.getFailureReason()).isEqualTo("Gateway indisponível");
                });
    }

    @Test
    void gatewayAuthErrorReturns502() throws Exception {
        when(gatewayClient.createPayment(any()))
                .thenThrow(new GatewayException(GatewayException.Kind.AUTHENTICATION, "Gateway recusou o token", 401));

        mvc.perform(authed(post(BASE)).content(VALID_PIX))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.retryable").value(false));
    }

    @Test
    void rateLimitReturns503WithRetryAfter() throws Exception {
        when(gatewayClient.createPayment(any()))
                .thenThrow(new GatewayException(GatewayException.Kind.RATE_LIMITED, "Limite excedido", 429));

        mvc.perform(authed(post(BASE)).content(VALID_PIX))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"));
    }

    @Test
    void failedPaymentCanBeRetried() throws Exception {
        when(gatewayClient.createPayment(any()))
                .thenThrow(new GatewayException(GatewayException.Kind.UNAVAILABLE, "Gateway indisponível", (Integer) null))
                .thenReturn(new GatewayPaymentResponse("payments_eee", "approved", null, "staging", true));

        MvcResult failed = mvc.perform(authed(post(BASE)).content(VALID_PIX))
                .andExpect(status().isServiceUnavailable())
                .andReturn();
        String id = objectMapper.readTree(failed.getResponse().getContentAsString()).get("paymentId").asText();

        mvc.perform(authed(post(BASE + "/" + id + "/retry")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.failureReason").doesNotExist());

        mvc.perform(authed(get(BASE + "/" + id + "/history")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].toStatus", org.hamcrest.Matchers.contains("PENDING", "FAILED", "PENDING", "APPROVED")));
    }

    @Test
    void retryOfPendingPaymentIsConflictAndDoesNotCallGateway() throws Exception {
        gatewayReturns("payments_retry", "pending");
        String id = createPayment(VALID_PIX).get("id").asText();

        mvc.perform(authed(post(BASE + "/" + id + "/retry")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentStatus").value("PENDING"))
                .andExpect(jsonPath("$.targetStatus").value("PENDING"));

        verify(gatewayClient, times(1)).createPayment(any());
        assertThat(paymentRepository.findById(UUID.fromString(id))).get()
                .satisfies(p -> {
                    assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
                    assertThat(p.getGatewayPaymentId()).isEqualTo("payments_retry");
                });
    }

    @Test
    void getsPaymentById() throws Exception {
        gatewayReturns("payments_fff", "approved");
        String id = createPayment(VALID_PIX).get("id").asText();

        mvc.perform(authed(get(BASE + "/" + id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void unknownPaymentReturns404() throws Exception {
        mvc.perform(authed(get(BASE + "/" + UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Pagamento não encontrado"));
    }

    @Test
    void invalidUuidReturns400() throws Exception {
        mvc.perform(authed(get(BASE + "/nao-e-uuid")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("deve ser um UUID válido"));
    }

    @Test
    void listsWithFiltersAndPagination() throws Exception {
        gatewayReturns("payments_g1", "approved");
        createPayment(VALID_PIX);
        gatewayReturns("payments_g2", "declined");
        createPayment(VALID_PIX.replace("APPROVED", "DECLINED"));

        mvc.perform(authed(get(BASE).param("status", "APPROVED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("APPROVED"));

        mvc.perform(authed(get(BASE).param("size", "1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(authed(get(BASE).param("status", "QUALQUER")))
                .andExpect(status().isBadRequest());

        mvc.perform(authed(get(BASE).param("size", "500")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void refundsApprovedPayment() throws Exception {
        gatewayReturns("payments_hhh", "approved");
        String id = createPayment(VALID_PIX).get("id").asText();
        when(gatewayClient.performAction(eq("payments_hhh"), eq(GatewayClient.Action.REFUND), anyString()))
                .thenReturn(new GatewayPaymentResponse("payments_hhh", "refunded", null, "staging", true));

        mvc.perform(authed(post(BASE + "/" + id + "/refund")).content("{\"reason\":\"Cliente pediu\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFUNDED"));

        verify(gatewayClient).performAction("payments_hhh", GatewayClient.Action.REFUND, "Cliente pediu");
    }

    @Test
    void refundIsConflictWhenPaymentWasRefundedConcurrently() throws Exception {
        gatewayReturns("payments_race", "approved");
        UUID id = UUID.fromString(createPayment(VALID_PIX).get("id").asText());
        when(gatewayClient.performAction(eq("payments_race"), eq(GatewayClient.Action.REFUND), anyString()))
                .thenAnswer(invocation -> {
                    // Simula outra requisição concluindo o estorno enquanto o gateway respondia.
                    tx.executeWithoutResult(status -> {
                        Payment p = paymentRepository.findById(id).orElseThrow();
                        p.transitionTo(PaymentStatus.REFUNDED, "Estorno concorrente");
                        paymentRepository.save(p);
                    });
                    return new GatewayPaymentResponse("payments_race", "refunded", null, "staging", true);
                });

        mvc.perform(authed(post(BASE + "/" + id + "/refund")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.targetStatus").value("REFUNDED"));

        mvc.perform(authed(get(BASE + "/" + id + "/history")))
                .andExpect(jsonPath("$[*].toStatus", org.hamcrest.Matchers.contains("PENDING", "APPROVED", "REFUNDED")));
    }

    @Test
    void cannotCancelApprovedPayment() throws Exception {
        gatewayReturns("payments_iii", "approved");
        String id = createPayment(VALID_PIX).get("id").asText();

        mvc.perform(authed(post(BASE + "/" + id + "/cancel")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.currentStatus").value("APPROVED"))
                .andExpect(jsonPath("$.targetStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.allowedTransitions[0]").value("REFUNDED"));

        verify(gatewayClient, never()).performAction(anyString(), any(), anyString());
    }

    @Test
    void cancelKeepsStatusWhenGatewayFails() throws Exception {
        gatewayReturns("payments_jjj", "pending");
        String id = createPayment(VALID_PIX).get("id").asText();
        when(gatewayClient.performAction(anyString(), any(), anyString()))
                .thenThrow(new GatewayException(GatewayException.Kind.UNAVAILABLE, "Gateway indisponível", (Integer) null));

        mvc.perform(authed(post(BASE + "/" + id + "/cancel")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"));

        assertThat(paymentRepository.findById(UUID.fromString(id))).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void cancelsPendingPayment() throws Exception {
        gatewayReturns("payments_kkk", "pending");
        String id = createPayment(VALID_PIX).get("id").asText();
        when(gatewayClient.performAction(anyString(), any(), anyString()))
                .thenReturn(new GatewayPaymentResponse("payments_kkk", "cancelled", null, "staging", true));

        mvc.perform(authed(post(BASE + "/" + id + "/cancel")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void openApiDocsArePublic() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/payments']").exists())
                .andExpect(jsonPath("$.paths['/webhooks/gateway']").exists());
    }
}
