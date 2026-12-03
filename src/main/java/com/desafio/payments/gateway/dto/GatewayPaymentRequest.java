package com.desafio.payments.gateway.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Corpo enviado para POST /payments no gateway.
 * {@code status} só é usado no sandbox para forçar o resultado (approved, declined, failed).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GatewayPaymentRequest(
        BigDecimal amount,
        String currency,
        String method,
        String description,
        String reference,
        String name,
        String email,
        String status,
        Map<String, String> metadata
) {
}
