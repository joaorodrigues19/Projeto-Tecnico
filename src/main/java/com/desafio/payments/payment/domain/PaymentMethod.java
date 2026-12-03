package com.desafio.payments.payment.domain;

public enum PaymentMethod {
    PIX,
    CREDIT_CARD,
    BOLETO;

    public String gatewayValue() {
        return name().toLowerCase();
    }
}
