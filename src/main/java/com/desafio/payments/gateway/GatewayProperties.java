package com.desafio.payments.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração do Gateway Juntos Se Faz, lida das variáveis de ambiente
 * GATEWAY_BASE_URL, GATEWAY_TOKEN e GATEWAY_TIMEOUT_MS.
 */
@ConfigurationProperties(prefix = "gateway")
public record GatewayProperties(String baseUrl, String token, Integer timeoutMs) {

    public GatewayProperties {
        if (timeoutMs == null || timeoutMs <= 0) {
            timeoutMs = 5000;
        }
    }

    public boolean hasToken() {
        return token != null && !token.isBlank();
    }
}
