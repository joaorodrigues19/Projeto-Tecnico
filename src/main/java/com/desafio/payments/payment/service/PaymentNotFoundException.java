package com.desafio.payments.payment.service;

import java.util.UUID;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(UUID id) {
        super("Pagamento %s não encontrado".formatted(id));
    }
}
