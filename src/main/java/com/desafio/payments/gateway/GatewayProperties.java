package com.desafio.payments.gateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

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
