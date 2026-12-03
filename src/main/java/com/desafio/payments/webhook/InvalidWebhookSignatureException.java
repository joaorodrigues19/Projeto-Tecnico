package com.desafio.payments.webhook;

public class InvalidWebhookSignatureException extends RuntimeException {

    public InvalidWebhookSignatureException() {
        super("Assinatura do webhook ausente ou inválida");
    }
}
