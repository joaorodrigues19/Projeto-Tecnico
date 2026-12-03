package com.desafio.payments.payment.web.dto;

import com.desafio.payments.payment.domain.PaymentMethod;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

@Schema(description = "Dados para criar um pagamento")
public record CreatePaymentRequest(
        @Schema(description = "Valor em reais, com até 2 casas decimais", example = "149.90",
                minimum = "0.01", maximum = "1000000.00", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "é obrigatório")
        @DecimalMin(value = "0.01", message = "deve ser maior ou igual a 0.01")
        @DecimalMax(value = "1000000.00", message = "deve ser menor ou igual a 1000000.00")
        @Digits(integer = 7, fraction = 2, message = "deve ter no máximo 2 casas decimais")
        BigDecimal amount,

        @Schema(description = "Moeda (ISO 4217). Apenas BRL é aceito; se omitido, usa BRL.", example = "BRL",
                defaultValue = "BRL")
        @Pattern(regexp = "BRL", message = "apenas BRL é suportado")
        String currency,

        @Schema(description = "Método de pagamento", example = "PIX", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "é obrigatório")
        PaymentMethod method,

        @Schema(description = "Descrição exibida ao cliente", example = "Curso online de Java", maxLength = 255)
        @Size(max = 255, message = "deve ter no máximo 255 caracteres")
        String description,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "é obrigatório")
        @Valid
        CustomerRequest customer,

        @Schema(description = "Código do pedido no sistema da loja", example = "PEDIDO-1001", maxLength = 64)
        @Size(max = 64, message = "deve ter no máximo 64 caracteres")
        @Pattern(regexp = "^[A-Za-z0-9_-]*$", message = "aceita apenas letras, números, '-' e '_'")
        String orderReference,

        @Schema(description = "Somente sandbox: força o resultado do gateway (APPROVED, DECLINED ou FAILED). "
                + "Se omitido, o pagamento fica PENDING aguardando confirmação via webhook.", example = "APPROVED")
        SimulatedStatus simulatedStatus
) {

    public String currencyOrDefault() {
        return currency == null || currency.isBlank() ? "BRL" : currency;
    }
}
