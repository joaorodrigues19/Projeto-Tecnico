package com.desafio.payments.gateway;

import com.desafio.payments.gateway.GatewayException.Kind;
import com.desafio.payments.gateway.dto.GatewayPaymentRequest;
import com.desafio.payments.gateway.dto.GatewayPaymentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Cliente HTTP do Gateway Juntos Se Faz (staging).
 * Toda falha é convertida em {@link GatewayException} com uma classificação clara.
 */
@Component
public class GatewayClient {

    private static final Logger log = LoggerFactory.getLogger(GatewayClient.class);

    public enum Action {
        CANCEL("cancel"),
        REFUND("refund");

        private final String path;

        Action(String path) {
            this.path = path;
        }

        public String path() {
            return path;
        }
    }

    private final RestClient restClient;
    private final GatewayProperties properties;

    public GatewayClient(RestClient gatewayRestClient, GatewayProperties properties) {
        this.restClient = gatewayRestClient;
        this.properties = properties;
    }

    public GatewayPaymentResponse createPayment(GatewayPaymentRequest request) {
        return execute("POST /payments", () -> restClient.post()
                .uri("/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .onStatus(status -> status.isError(), this::handleError)
                .body(GatewayPaymentResponse.class));
    }

    public GatewayPaymentResponse performAction(String gatewayPaymentId, Action action, String reason) {
        return execute("POST /payments/{id}/" + action.path(), () -> restClient.post()
                .uri("/payments/{id}/{action}", gatewayPaymentId, action.path())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reason", reason == null ? "" : reason))
                .retrieve()
                .onStatus(status -> status.isError(), this::handleError)
                .body(GatewayPaymentResponse.class));
    }

    private GatewayPaymentResponse execute(String operation, Supplier<GatewayPaymentResponse> call) {
        if (!properties.hasToken()) {
            throw new GatewayException(Kind.AUTHENTICATION,
                    "Token do gateway não configurado (variável GATEWAY_TOKEN)", (Integer) null);
        }
        long start = System.currentTimeMillis();
        try {
            GatewayPaymentResponse response = call.get();
            if (response == null || response.id() == null || response.id().isBlank()) {
                throw new GatewayException(Kind.INVALID_RESPONSE, "Gateway respondeu sem o id do pagamento", (Integer) null);
            }
            log.info("Gateway {} ok em {} ms (gatewayId={}, status={})",
                    operation, System.currentTimeMillis() - start, response.id(), response.status());
            return response;
        } catch (GatewayException e) {
            log.warn("Gateway {} falhou em {} ms: kind={} upstreamStatus={} message={}",
                    operation, System.currentTimeMillis() - start, e.getKind(), e.getUpstreamStatus(), e.getMessage());
            throw e;
        } catch (ResourceAccessException e) {
            log.warn("Gateway {} inacessível após {} ms: {}", operation, System.currentTimeMillis() - start, e.getMessage());
            throw new GatewayException(Kind.UNAVAILABLE, "Gateway indisponível ou sem resposta (timeout)", e);
        } catch (RestClientException e) {
            log.warn("Gateway {} retornou resposta inválida: {}", operation, e.getMessage());
            throw new GatewayException(Kind.INVALID_RESPONSE, "Resposta do gateway não pôde ser interpretada", e);
        }
    }

    private void handleError(HttpRequest request, ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        Kind kind;
        String message;
        if (status == 401 || status == 403) {
            kind = Kind.AUTHENTICATION;
            message = "Gateway recusou o token de acesso";
        } else if (status == 429) {
            kind = Kind.RATE_LIMITED;
            message = "Limite de requisições do gateway excedido";
        } else if (status >= 500) {
            kind = Kind.UNAVAILABLE;
            message = "Gateway retornou erro interno";
        } else {
            kind = Kind.REJECTED;
            message = "Gateway recusou a requisição";
        }
        throw new GatewayException(kind, message + " (HTTP " + status + ")", status);
    }
}
