package com.desafio.payments.payment.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Pagamento de um pedido da loja. Toda mudança de status passa por {@link #transitionTo},
 * que aplica as regras de {@link PaymentStatus} e grava o histórico.
 */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "gateway_payment_id", length = 100)
    private String gatewayPaymentId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 20)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "customer_name", nullable = false, length = 120)
    private String customerName;

    @Column(name = "customer_email", nullable = false, length = 160)
    private String customerEmail;

    @Column(name = "order_reference", length = 64)
    private String orderReference;

    @Column(name = "pix_code", length = 1000)
    private String pixCode;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "idempotency_key", length = 100, unique = true)
    private String idempotencyKey;

    @Column(name = "request_hash", length = 64)
    private String requestHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @OneToMany(mappedBy = "payment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    private List<PaymentStatusHistory> history = new ArrayList<>();

    protected Payment() {
        // exigido pelo JPA
    }

    public static Payment create(BigDecimal amount,
                                 String currency,
                                 PaymentMethod method,
                                 String description,
                                 String customerName,
                                 String customerEmail,
                                 String orderReference,
                                 String idempotencyKey,
                                 String requestHash) {
        Payment payment = new Payment();
        payment.amount = Objects.requireNonNull(amount, "amount");
        payment.currency = Objects.requireNonNull(currency, "currency");
        payment.method = Objects.requireNonNull(method, "method");
        payment.description = description;
        payment.customerName = Objects.requireNonNull(customerName, "customerName");
        payment.customerEmail = Objects.requireNonNull(customerEmail, "customerEmail");
        payment.orderReference = orderReference;
        payment.idempotencyKey = idempotencyKey;
        payment.requestHash = requestHash;
        payment.status = PaymentStatus.PENDING;
        payment.history.add(new PaymentStatusHistory(payment, null, PaymentStatus.PENDING, "Pagamento criado"));
        return payment;
    }

    /**
     * Muda o status validando a transição. Transição para o mesmo status é ignorada.
     *
     * @return true se o status mudou
     */
    public boolean transitionTo(PaymentStatus target, String reason) {
        Objects.requireNonNull(target, "target");
        if (target == status) {
            return false;
        }
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(id, status, target);
        }
        history.add(new PaymentStatusHistory(this, status, target, reason));
        status = target;
        if (target == PaymentStatus.FAILED) {
            failureReason = reason;
        } else if (target == PaymentStatus.PENDING) {
            failureReason = null;
        }
        return true;
    }

    /** Valida, sem alterar nada, se a transição seria aceita. */
    public void ensureCanTransitionTo(PaymentStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(id, status, target);
        }
    }

    public void registerGatewayData(String gatewayPaymentId, String pixCode) {
        if (gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
            this.gatewayPaymentId = gatewayPaymentId;
        }
        if (pixCode != null && !pixCode.isBlank()) {
            this.pixCode = pixCode;
        }
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getGatewayPaymentId() {
        return gatewayPaymentId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public String getPixCode() {
        return pixCode;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }

    public List<PaymentStatusHistory> getHistory() {
        return Collections.unmodifiableList(history);
    }
}
