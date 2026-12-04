package com.desafio.payments.webhook;

import com.desafio.payments.gateway.GatewayClient;
import com.desafio.payments.gateway.dto.GatewayPaymentResponse;
import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebhookIntegrationTest {

    private static final String WEBHOOK = "/webhooks/gateway";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WebhookSignatureVerifier signer;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private ProcessedWebhookEventRepository eventRepository;

    @MockitoBean
    private GatewayClient gatewayClient;

    @BeforeEach
    void cleanDatabase() {
        eventRepository.deleteAll();
        paymentRepository.deleteAll();
    }

    private UUID createPendingPayment(String gatewayId) throws Exception {
        when(gatewayClient.createPayment(any()))
                .thenReturn(new GatewayPaymentResponse(gatewayId, "pending", "000201PIX", "staging", true));
        MvcResult result = mvc.perform(post("/api/v1/payments")
                        .header("X-API-Key", "test-api-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "amount": 59.90,
                                  "method": "PIX",
                                  "customer": { "name": "João", "email": "joao@example.com" }
                                }"""))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
    }

    private static String event(String eventId, String gatewayId, String status) {
        return """
                {"id":"%s","type":"payment.updated","data":{"id":"%s","status":"%s"}}"""
                .formatted(eventId, gatewayId, status);
    }

    private MvcResult send(String body, String signature) throws Exception {
        var request = post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body);
        if (signature != null) {
            request.header(WebhookSignatureVerifier.HEADER, signature);
        }
        return mvc.perform(request).andReturn();
    }

    @Test
    void validWebhookApprovesPendingPayment() throws Exception {
        UUID id = createPendingPayment("payments_wh1");
        String body = event("evt_1", "payments_wh1", "approved");

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("evt_1"))
                .andExpect(jsonPath("$.result").value("PROCESSED"));

        assertThat(paymentRepository.findById(id)).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void repeatedEventIsAppliedOnlyOnce() throws Exception {
        createPendingPayment("payments_wh2");
        String body = event("evt_2", "payments_wh2", "approved");

        send(body, signer.sign(body));
        MvcResult second = send(body, signer.sign(body));

        assertThat(second.getResponse().getStatus()).isEqualTo(200);
        assertThat(second.getResponse().getContentAsString()).contains("DUPLICATE");
        assertThat(eventRepository.count()).isEqualTo(1);
    }

    @Test
    void invalidTransitionIsIgnored() throws Exception {
        UUID id = createPendingPayment("payments_wh3");
        String approve = event("evt_3a", "payments_wh3", "approved");
        send(approve, signer.sign(approve));

        String cancel = event("evt_3b", "payments_wh3", "cancelled");
        MvcResult result = send(cancel, signer.sign(cancel));

        assertThat(result.getResponse().getContentAsString()).contains("IGNORED");
        assertThat(paymentRepository.findById(id)).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.APPROVED);
    }

    @Test
    void rejectsMissingOrWrongSignature() throws Exception {
        UUID id = createPendingPayment("payments_wh4");
        String body = event("evt_4", "payments_wh4", "approved");

        assertThat(send(body, null).getResponse().getStatus()).isEqualTo(401);
        assertThat(send(body, "sha256=00ff").getResponse().getStatus()).isEqualTo(401);
        assertThat(send(body, signer.sign(body + " ")).getResponse().getStatus()).isEqualTo(401);

        assertThat(paymentRepository.findById(id)).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.PENDING);
        assertThat(eventRepository.count()).isZero();
    }

    @Test
    void rejectsEventWithoutRequiredFields() throws Exception {
        String body = "{\"type\":\"payment.updated\",\"data\":{\"status\":\"approved\"}}";

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownPaymentIsConflictAndNotRecorded() throws Exception {
        String body = event("evt_5", "payments_inexistente", "approved");

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Pagamento ainda não encontrado"));

        assertThat(eventRepository.count()).isZero();
    }

    @Test
    void eventResentAfterPaymentExistsIsProcessed() throws Exception {
        String body = event("evt_6", "payments_wh6", "approved");

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isConflict());

        UUID id = createPendingPayment("payments_wh6");

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("PROCESSED"));

        assertThat(paymentRepository.findById(id)).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.APPROVED);
        assertThat(eventRepository.count()).isEqualTo(1);
    }

    @Test
    void unknownStatusIsConflictAndNotRecorded() throws Exception {
        UUID id = createPendingPayment("payments_wh7");
        String body = event("evt_7", "payments_wh7", "status_novo");

        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                        .header(WebhookSignatureVerifier.HEADER, signer.sign(body)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Status desconhecido"));

        assertThat(eventRepository.count()).isZero();
        assertThat(paymentRepository.findById(id)).get()
                .extracting(p -> p.getStatus())
                .isEqualTo(PaymentStatus.PENDING);
    }
}
