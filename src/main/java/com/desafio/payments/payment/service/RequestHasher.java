package com.desafio.payments.payment.service;

import com.desafio.payments.payment.web.dto.CreatePaymentRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Gera um hash SHA-256 dos dados de criação, usado para detectar reuso da
 * mesma Idempotency-Key com um corpo diferente.
 */
final class RequestHasher {

    private RequestHasher() {
    }

    static String hash(CreatePaymentRequest request) {
        String canonical = String.join("|",
                request.amount() == null ? "" : request.amount().stripTrailingZeros().toPlainString(),
                request.currencyOrDefault(),
                Objects.toString(request.method(), ""),
                Objects.toString(request.description(), ""),
                request.customer() == null ? "" : Objects.toString(request.customer().name(), ""),
                request.customer() == null || request.customer().email() == null
                        ? "" : request.customer().email().toLowerCase(Locale.ROOT),
                Objects.toString(request.orderReference(), ""),
                Objects.toString(request.simulatedStatus(), ""));
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }
}
