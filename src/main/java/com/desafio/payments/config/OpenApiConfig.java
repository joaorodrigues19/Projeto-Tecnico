package com.desafio.payments.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    static final String API_KEY_SCHEME = "ApiKey";

    @Bean
    public OpenAPI paymentsOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Payments API — Loja Digital")
                        .version("1.0.0")
                        .description("""
                                API de pagamentos de uma loja de produtos digitais, integrada ao
                                **Gateway Juntos Se Faz (staging)**.

                                **Como testar aqui:** clique em **Authorize**, informe o valor de `API_KEY`
                                (do seu `.env`) e use os exemplos de cada endpoint.

                                **Ciclo de vida:** `PENDING` → `APPROVED` | `DECLINED` | `FAILED` | `CANCELLED` | `EXPIRED`;
                                `APPROVED` → `REFUNDED`; `FAILED` → `PENDING` (retry).

                                **Erros** seguem o padrão Problem Details (RFC 9457), com `Content-Type: application/problem+json`."""))
                .components(new Components().addSecuritySchemes(API_KEY_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(ApiKeyAuthFilter.HEADER)
                        .description("Chave definida na variável de ambiente API_KEY")))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME));
    }
}
