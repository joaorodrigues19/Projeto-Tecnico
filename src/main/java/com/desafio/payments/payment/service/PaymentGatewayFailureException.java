package com.desafio.payments.payment.service;

import com.desafio.payments.gateway.GatewayException;
import com.desafio.payments.payment.domain.PaymentStatus;

import java.util.UUID;

/**
 * A operação no gateway falhou. Carrega o pagamento afetado para o cliente saber em que estado ele ficou.
 */
public class PaymentGatewayFailureException extends RuntimeException {

    private final UUID paymentId;
    private final PaymentStatus paymentStatus;
    private final GatewayException.Kind kind;
    private final boolean retryable;

    public PaymentGatewayFailureException(UUID paymentId, PaymentStatus paymentStatus, GatewayException cause) {
        super(cause.getMessage(), cause);
        this.paymentId = paymentId;
        this.paymentStatus = paymentStatus;
        this.kind = cause.getKind();
        this.retryable = cause.isRetryable();
    }

    public UUID getPaymentId() {
        return paymentId;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public GatewayException.Kind getKind() {
        return kind;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
