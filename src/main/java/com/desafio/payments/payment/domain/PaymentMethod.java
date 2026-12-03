package com.desafio.payments.payment.domain;

/**
 * Métodos de pagamento aceitos pela loja. O valor enviado ao gateway é o nome em minúsculas.
 */
public enum PaymentMethod {
    PIX,
    CREDIT_CARD,
    BOLETO;

    public String gatewayValue() {
        return name().toLowerCase();
    }
}
