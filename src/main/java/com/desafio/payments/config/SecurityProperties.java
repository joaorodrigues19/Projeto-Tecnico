package com.desafio.payments.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "security")
public record SecurityProperties(
        @NotBlank(message = "defina a variável de ambiente API_KEY") String apiKey,
        @NotBlank(message = "defina a variável de ambiente WEBHOOK_SECRET") String webhookSecret
) {
}
