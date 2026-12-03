package com.desafio.payments.gateway.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Campos da resposta do gateway que usamos. Campos desconhecidos são ignorados.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GatewayPaymentResponse(
        String id,
        String status,
        @JsonProperty("pix_code") String pixCode,
        String environment,
        Boolean simulated
) {
}
