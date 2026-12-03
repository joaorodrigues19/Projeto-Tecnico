package com.desafio.payments.payment.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Estados possíveis de um pagamento e as transições permitidas entre eles.
 *
 * <pre>
 * PENDING  -> APPROVED | DECLINED | FAILED | CANCELLED | EXPIRED
 * FAILED   -> PENDING (nova tentativa)
 * APPROVED -> REFUNDED
 * DECLINED, CANCELLED, REFUNDED, EXPIRED são estados finais.
 * </pre>
 *
 * O gateway de staging não valida transições, por isso esta regra vive na nossa API.
 */
public enum PaymentStatus {
    PENDING,
    APPROVED,
    DECLINED,
    FAILED,
    CANCELLED,
    REFUNDED,
    EXPIRED;

    private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED = Map.of(
            PENDING, EnumSet.of(APPROVED, DECLINED, FAILED, CANCELLED, EXPIRED),
            FAILED, EnumSet.of(PENDING),
            APPROVED, EnumSet.of(REFUNDED),
            DECLINED, EnumSet.noneOf(PaymentStatus.class),
            CANCELLED, EnumSet.noneOf(PaymentStatus.class),
            REFUNDED, EnumSet.noneOf(PaymentStatus.class),
            EXPIRED, EnumSet.noneOf(PaymentStatus.class)
    );

    public boolean canTransitionTo(PaymentStatus target) {
        return ALLOWED.get(this).contains(target);
    }

    public Set<PaymentStatus> allowedTransitions() {
        return Collections.unmodifiableSet(ALLOWED.get(this));
    }

    public boolean isFinal() {
        return ALLOWED.get(this).isEmpty();
    }
}
