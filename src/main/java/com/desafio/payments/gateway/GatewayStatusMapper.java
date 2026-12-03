package com.desafio.payments.gateway;

import com.desafio.payments.payment.domain.PaymentStatus;

import java.util.Locale;
import java.util.Optional;

/**
 * Converte o status textual do gateway para o status interno.
 */
public final class GatewayStatusMapper {

    private GatewayStatusMapper() {
    }

    public static Optional<PaymentStatus> toPaymentStatus(String gatewayStatus) {
        if (gatewayStatus == null || gatewayStatus.isBlank()) {
            return Optional.empty();
        }
        return switch (gatewayStatus.trim().toLowerCase(Locale.ROOT)) {
            case "pending" -> Optional.of(PaymentStatus.PENDING);
            case "approved", "confirmed", "captured", "paid" -> Optional.of(PaymentStatus.APPROVED);
            case "declined" -> Optional.of(PaymentStatus.DECLINED);
            case "failed" -> Optional.of(PaymentStatus.FAILED);
            case "cancelled", "canceled" -> Optional.of(PaymentStatus.CANCELLED);
            case "refunded" -> Optional.of(PaymentStatus.REFUNDED);
            case "expired" -> Optional.of(PaymentStatus.EXPIRED);
            default -> Optional.empty();
        };
    }
}
