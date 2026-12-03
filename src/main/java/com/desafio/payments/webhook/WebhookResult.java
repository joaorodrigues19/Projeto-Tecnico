package com.desafio.payments.webhook;

public enum WebhookResult {
    /** O status do pagamento foi atualizado. */
    PROCESSED,
    /** Evento válido, mas sem efeito (pagamento desconhecido, status igual ou transição não permitida). */
    IGNORED,
    /** Evento já recebido antes; nada foi feito. */
    DUPLICATE
}
