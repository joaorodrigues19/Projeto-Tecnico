package com.desafio.payments.payment.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    private static Payment newPayment() {
        return Payment.create(new BigDecimal("149.90"), "BRL", PaymentMethod.PIX, "Curso",
                "Maria", "maria@example.com", "PEDIDO-1", null, "hash");
    }

    @Test
    void newPaymentStartsPendingWithHistory() {
        Payment payment = newPayment();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getHistory()).hasSize(1);
        assertThat(payment.getHistory().get(0).getFromStatus()).isNull();
        assertThat(payment.getHistory().get(0).getToStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void approvedPaymentCanBeRefunded() {
        Payment payment = newPayment();

        payment.transitionTo(PaymentStatus.APPROVED, "ok");
        payment.transitionTo(PaymentStatus.REFUNDED, "estorno");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getHistory()).extracting(PaymentStatusHistory::getToStatus)
                .containsExactly(PaymentStatus.PENDING, PaymentStatus.APPROVED, PaymentStatus.REFUNDED);
    }

    @Test
    void pendingPaymentCannotBeRefunded() {
        Payment payment = newPayment();

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.REFUNDED, "estorno"))
                .isInstanceOf(InvalidStatusTransitionException.class)
                .hasMessageContaining("PENDING")
                .hasMessageContaining("REFUNDED");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getHistory()).hasSize(1);
    }

    @Test
    void transitionToSameStatusIsRejected() {
        Payment payment = newPayment();

        assertThatThrownBy(() -> payment.transitionTo(PaymentStatus.PENDING, "de novo"))
                .isInstanceOf(InvalidStatusTransitionException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.getHistory()).hasSize(1);
    }

    @Test
    void failedKeepsReasonAndRetryClearsIt() {
        Payment payment = newPayment();

        payment.transitionTo(PaymentStatus.FAILED, "timeout");
        assertThat(payment.getFailureReason()).isEqualTo("timeout");

        payment.transitionTo(PaymentStatus.PENDING, "retry");
        assertThat(payment.getFailureReason()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"DECLINED", "CANCELLED", "REFUNDED", "EXPIRED"})
    void finalStatusesAllowNoTransition(PaymentStatus status) {
        assertThat(status.isFinal()).isTrue();
        for (PaymentStatus target : PaymentStatus.values()) {
            assertThat(status.canTransitionTo(target)).isFalse();
        }
    }
}
