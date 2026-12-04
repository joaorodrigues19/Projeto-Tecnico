package com.desafio.payments.payment.domain;

import lombok.Getter;

import java.util.UUID;

@Getter
public class InvalidStatusTransitionException extends RuntimeException {

    private final UUID paymentId;
    private final PaymentStatus currentStatus;
    private final PaymentStatus targetStatus;

    public InvalidStatusTransitionException(UUID paymentId, PaymentStatus currentStatus, PaymentStatus targetStatus) {
        super("Pagamento com status %s não pode passar para %s".formatted(currentStatus, targetStatus));
        this.paymentId = paymentId;
        this.currentStatus = currentStatus;
        this.targetStatus = targetStatus;
    }
}
