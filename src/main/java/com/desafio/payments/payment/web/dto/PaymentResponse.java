package com.desafio.payments.payment.web.dto;

import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentMethod;
import com.desafio.payments.payment.domain.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Pagamento")
public record PaymentResponse(
        @Schema(description = "ID do pagamento nesta API", example = "3f6c1a52-8d7e-4c1b-9a8e-2b5f0d4e7c11")
        UUID id,
        @Schema(description = "ID do pagamento no gateway", example = "payments_0123456789abcdef")
        String gatewayPaymentId,
        @Schema(example = "APPROVED")
        PaymentStatus status,
        @Schema(example = "149.90")
        BigDecimal amount,
        @Schema(example = "BRL")
        String currency,
        @Schema(example = "PIX")
        PaymentMethod method,
        @Schema(example = "Curso online de Java")
        String description,
        CustomerResponse customer,
        @Schema(example = "PEDIDO-1001")
        String orderReference,
        @Schema(description = "Código Pix copia-e-cola (apenas para PIX)", example = "00020126580014br.gov.bcb.pix...")
        String pixCode,
        @Schema(description = "Motivo da falha, quando status = FAILED")
        String failureReason,
        @Schema(example = "2026-12-03T23:10:00Z")
        Instant createdAt,
        @Schema(example = "2026-12-03T23:10:01Z")
        Instant updatedAt
) {

    public record CustomerResponse(
            @Schema(example = "Maria Silva") String name,
            @Schema(example = "maria.silva@example.com") String email) {
    }

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getGatewayPaymentId(),
                payment.getStatus(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getMethod(),
                payment.getDescription(),
                new CustomerResponse(payment.getCustomerName(), payment.getCustomerEmail()),
                payment.getOrderReference(),
                payment.getPixCode(),
                payment.getFailureReason(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}
