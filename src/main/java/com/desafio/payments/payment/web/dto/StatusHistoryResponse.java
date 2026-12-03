package com.desafio.payments.payment.web.dto;

import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.domain.PaymentStatusHistory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Mudança de status de um pagamento")
public record StatusHistoryResponse(
        @Schema(description = "Status anterior (nulo na criação)", example = "PENDING")
        PaymentStatus fromStatus,
        @Schema(example = "APPROVED")
        PaymentStatus toStatus,
        @Schema(example = "Status informado pelo gateway")
        String reason,
        @Schema(example = "2026-12-03T23:10:01Z")
        Instant createdAt
) {

    public static StatusHistoryResponse from(PaymentStatusHistory history) {
        return new StatusHistoryResponse(
                history.getFromStatus(),
                history.getToStatus(),
                history.getReason(),
                history.getCreatedAt()
        );
    }
}
