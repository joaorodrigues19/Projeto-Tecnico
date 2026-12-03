package com.desafio.payments.payment.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Motivo opcional da ação")
public record ActionRequest(
        @Schema(description = "Motivo informado pelo cliente ou operador", example = "Cliente desistiu da compra",
                maxLength = 255)
        @Size(max = 255, message = "deve ter no máximo 255 caracteres")
        String reason
) {
}
