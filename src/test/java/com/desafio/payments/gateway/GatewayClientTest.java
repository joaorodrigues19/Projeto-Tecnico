package com.desafio.payments.gateway;

import com.desafio.payments.gateway.GatewayException.Kind;
import com.desafio.payments.gateway.dto.GatewayPaymentRequest;
import com.desafio.payments.gateway.dto.GatewayPaymentResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class GatewayClientTest {

    private static final String BASE_URL = "http://gateway.test/api/v1";

    private MockRestServiceServer server;
    private GatewayClient client;

    private static final GatewayPaymentRequest REQUEST = new GatewayPaymentRequest(
            new BigDecimal("149.90"), "BRL", "pix", "Curso", "ref-1", "Maria", "maria@example.com", "approved", null);

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GatewayClient(builder.build(), new GatewayProperties(BASE_URL, "token", 1000));
    }

    @Test
    void createsPaymentAndMapsResponse() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.amount").value(149.9))
                .andExpect(jsonPath("$.method").value("pix"))
                .andExpect(jsonPath("$.status").value("approved"))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"id":"payments_123","status":"approved","pix_code":"000201PIX",
                                 "environment":"staging","simulated":true,"extra":"ignored"}"""));

        GatewayPaymentResponse response = client.createPayment(REQUEST);

        assertThat(response.id()).isEqualTo("payments_123");
        assertThat(response.status()).isEqualTo("approved");
        assertThat(response.pixCode()).isEqualTo("000201PIX");
        server.verify();
    }

    @Test
    void callsActionEndpoint() {
        server.expect(requestTo(BASE_URL + "/payments/payments_123/refund"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.reason").value("estorno"))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"payments_123\",\"status\":\"refunded\"}"));

        GatewayPaymentResponse response = client.performAction("payments_123", GatewayClient.Action.REFUND, "estorno");

        assertThat(response.status()).isEqualTo("refunded");
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "401, AUTHENTICATION",
            "422, REJECTED",
            "400, REJECTED",
            "429, RATE_LIMITED",
            "500, UNAVAILABLE",
            "503, UNAVAILABLE"
    })
    void mapsHttpErrors(int status, Kind expectedKind) {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"x\"}"));

        assertThatThrownBy(() -> client.createPayment(REQUEST))
                .isInstanceOf(GatewayException.class)
                .satisfies(e -> {
                    GatewayException ge = (GatewayException) e;
                    assertThat(ge.getKind()).isEqualTo(expectedKind);
                    assertThat(ge.getUpstreamStatus()).isEqualTo(status);
                });
    }

    @Test
    void timeoutBecomesUnavailable() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> client.createPayment(REQUEST))
                .isInstanceOf(GatewayException.class)
                .satisfies(e -> {
                    GatewayException ge = (GatewayException) e;
                    assertThat(ge.getKind()).isEqualTo(Kind.UNAVAILABLE);
                    assertThat(ge.isRetryable()).isTrue();
                });
    }

    @Test
    void responseWithoutIdIsInvalid() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":\"pending\"}"));

        assertThatThrownBy(() -> client.createPayment(REQUEST))
                .isInstanceOf(GatewayException.class)
                .extracting(e -> ((GatewayException) e).getKind())
                .isEqualTo(Kind.INVALID_RESPONSE);
    }

    @Test
    void malformedJsonIsInvalidResponse() {
        server.expect(requestTo(BASE_URL + "/payments"))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("not-json"));

        assertThatThrownBy(() -> client.createPayment(REQUEST))
                .isInstanceOf(GatewayException.class)
                .extracting(e -> ((GatewayException) e).getKind())
                .isEqualTo(Kind.INVALID_RESPONSE);
    }

    @Test
    void missingTokenFailsWithoutCallingGateway() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        MockRestServiceServer noCalls = MockRestServiceServer.bindTo(builder).build();
        GatewayClient noToken = new GatewayClient(builder.build(), new GatewayProperties(BASE_URL, "", 1000));

        assertThatThrownBy(() -> noToken.createPayment(REQUEST))
                .isInstanceOf(GatewayException.class)
                .extracting(e -> ((GatewayException) e).getKind())
                .isEqualTo(Kind.AUTHENTICATION);
        noCalls.verify();
    }
}
