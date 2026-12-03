package com.desafio.payments.payment.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados do cliente que está pagando")
public record CustomerRequest(
        @Schema(description = "Nome completo do cliente", example = "Maria Silva", maxLength = 120)
        @NotBlank(message = "é obrigatório")
        @Size(max = 120, message = "deve ter no máximo 120 caracteres")
        String name,

        @Schema(description = "E-mail do cliente", example = "maria.silva@example.com", maxLength = 160)
        @NotBlank(message = "é obrigatório")
        @Email(message = "deve ser um e-mail válido")
        @Size(max = 160, message = "deve ter no máximo 160 caracteres")
        String email
) {
}
