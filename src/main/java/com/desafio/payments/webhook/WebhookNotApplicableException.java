package com.desafio.payments.webhook;

import lombok.Getter;

/**
 * Evento que ainda não pode ser aplicado. Não é gravado como processado e a resposta é 409,
 * para que o gateway reenvie mais tarde.
 */
@Getter
public class WebhookNotApplicableException extends RuntimeException {

    private final String title;

    private WebhookNotApplicableException(String title, String message) {
        super(message);
        this.title = title;
    }

    public static WebhookNotApplicableException paymentNotFound(String gatewayPaymentId) {
        return new WebhookNotApplicableException("Pagamento ainda não encontrado",
                "Nenhum pagamento com gatewayPaymentId '" + gatewayPaymentId + "'. Reenvie o evento mais tarde.");
    }

    public static WebhookNotApplicableException unknownStatus(String status) {
        return new WebhookNotApplicableException("Status desconhecido",
                "Status '" + status + "' não é reconhecido. Reenvie o evento mais tarde.");
    }
}
