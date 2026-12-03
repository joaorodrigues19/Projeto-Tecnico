package com.desafio.payments.payment.repository;

import com.desafio.payments.payment.domain.Payment;
import com.desafio.payments.payment.domain.PaymentMethod;
import com.desafio.payments.payment.domain.PaymentStatus;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;

/**
 * Filtros opcionais da listagem de pagamentos. Filtros nulos são ignorados.
 */
public final class PaymentSpecifications {

    private PaymentSpecifications() {
    }

    public static Specification<Payment> withFilters(PaymentStatus status,
                                                     PaymentMethod method,
                                                     String customerEmail,
                                                     Instant from,
                                                     Instant to) {
        return Specification.allOf(
                hasStatus(status),
                hasMethod(method),
                hasCustomerEmail(customerEmail),
                createdFrom(from),
                createdBefore(to)
        );
    }

    private static Specification<Payment> hasStatus(PaymentStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    private static Specification<Payment> hasMethod(PaymentMethod method) {
        return (root, query, cb) -> method == null ? null : cb.equal(root.get("method"), method);
    }

    private static Specification<Payment> hasCustomerEmail(String email) {
        return (root, query, cb) -> email == null || email.isBlank()
                ? null
                : cb.equal(cb.lower(root.<String>get("customerEmail")), email.trim().toLowerCase());
    }

    private static Specification<Payment> createdFrom(Instant from) {
        return (root, query, cb) -> from == null ? null : cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from);
    }

    private static Specification<Payment> createdBefore(Instant to) {
        return (root, query, cb) -> to == null ? null : cb.lessThan(root.<Instant>get("createdAt"), to);
    }
}
