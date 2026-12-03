package com.desafio.payments.webhook;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento de webhook já recebido. A restrição única em event_id garante idempotência.
 */
@Entity
@Table(name = "processed_webhook_events")
public class ProcessedWebhookEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "event_id", nullable = false, length = 100, unique = true)
    private String eventId;

    @Column(name = "event_type", length = 60)
    private String eventType;

    @Column(name = "gateway_payment_id", length = 100)
    private String gatewayPaymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 20)
    private WebhookResult result;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected ProcessedWebhookEvent() {
        // exigido pelo JPA
    }

    public ProcessedWebhookEvent(String eventId, String eventType, String gatewayPaymentId, WebhookResult result) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.gatewayPaymentId = gatewayPaymentId;
        this.result = result;
        this.receivedAt = Instant.now();
    }

    public String getEventId() {
        return eventId;
    }

    public WebhookResult getResult() {
        return result;
    }
}
