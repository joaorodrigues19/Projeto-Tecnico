package com.desafio.payments.webhook;

import com.desafio.payments.common.error.InvalidRequestException;
import com.desafio.payments.gateway.GatewayStatusMapper;
import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentStatus;
import com.desafio.payments.payment.repository.PaymentRepository;
import com.desafio.payments.payment.service.PaymentService;
import com.desafio.payments.webhook.dto.WebhookAckResponse;
import com.desafio.payments.webhook.dto.WebhookEventRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private final WebhookSignatureVerifier signatureVerifier;
    private final ProcessedWebhookEventRepository eventRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    @Transactional
    public WebhookAckResponse process(String rawBody, String signature) {
        if (!signatureVerifier.isValid(rawBody, signature)) {
            throw new InvalidWebhookSignatureException();
        }

        WebhookEventRequest event = parse(rawBody);

        if (eventRepository.existsByEventId(event.id())) {
            log.info("Webhook {} já processado; ignorando repetição", event.id());
            return new WebhookAckResponse(event.id(), WebhookResult.DUPLICATE);
        }

        WebhookResult result = apply(event);
        eventRepository.saveAndFlush(
                new ProcessedWebhookEvent(event.id(), event.type(), event.data().id(), result));
        log.info("Webhook {} ({}) para gatewayId={}: {}", event.id(), event.type(), event.data().id(), result);
        return new WebhookAckResponse(event.id(), result);
    }

    public String eventIdOf(String rawBody) {
        try {
            WebhookEventRequest event = objectMapper.readValue(rawBody, WebhookEventRequest.class);
            return event == null ? null : event.id();
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private WebhookResult apply(WebhookEventRequest event) {
        Optional<PaymentStatus> target = GatewayStatusMapper.toPaymentStatus(event.data().status());
        if (target.isEmpty()) {
            log.warn("Webhook {} com status desconhecido '{}'; não gravado", event.id(), event.data().status());
            throw WebhookNotApplicableException.unknownStatus(event.data().status());
        }

        Optional<Payment> payment = paymentRepository.findByGatewayPaymentId(event.data().id());
        if (payment.isEmpty()) {
            log.warn("Webhook {} para pagamento desconhecido gatewayId={}; não gravado", event.id(), event.data().id());
            throw WebhookNotApplicableException.paymentNotFound(event.data().id());
        }

        boolean changed = paymentService.applyGatewayStatus(
                payment.get(), target.get(), "Notificação do gateway (evento " + event.id() + ")");
        return changed ? WebhookResult.PROCESSED : WebhookResult.IGNORED;
    }

    private WebhookEventRequest parse(String rawBody) {
        WebhookEventRequest event;
        try {
            event = objectMapper.readValue(rawBody, WebhookEventRequest.class);
        } catch (JsonProcessingException e) {
            throw new InvalidRequestException("body", "JSON inválido");
        }
        if (event == null || isBlank(event.id()) || event.id().length() > 100) {
            throw new InvalidRequestException("id", "é obrigatório e deve ter no máximo 100 caracteres");
        }
        if (event.data() == null || isBlank(event.data().id())) {
            throw new InvalidRequestException("data.id", "é obrigatório");
        }
        if (isBlank(event.data().status())) {
            throw new InvalidRequestException("data.status", "é obrigatório");
        }
        return event;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
