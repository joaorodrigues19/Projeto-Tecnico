package com.desafio.payments.payment.service;

public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException() {
        super("A Idempotency-Key informada já foi usada com outros dados de pagamento");
    }
}
