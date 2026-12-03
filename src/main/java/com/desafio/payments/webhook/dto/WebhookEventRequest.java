package com.desafio.payments.webhook.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;

@JsonIgnoreProperties(ignoreUnknown = true)
@Schema(description = "Notificação de mudança de status enviada pelo gateway")
public record WebhookEventRequest(
        @Schema(description = "ID único do evento (usado para idempotência)", example = "evt_20261203_0001")
        String id,
        @Schema(description = "Tipo do evento", example = "payment.updated")
        String type,
        Data data
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "WebhookEventData")
    public record Data(
            @Schema(description = "ID do pagamento no gateway", example = "payments_0123456789abcdef")
            String id,
            @Schema(description = "Novo status no gateway", example = "approved")
            String status
    ) {
    }
}
