package com.desafio.payments.webhook.dto;

import com.desafio.payments.webhook.WebhookResult;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Confirmação de recebimento do webhook")
public record WebhookAckResponse(
        @Schema(example = "evt_20261203_0001") String eventId,
        @Schema(example = "PROCESSED") WebhookResult result
) {
}
