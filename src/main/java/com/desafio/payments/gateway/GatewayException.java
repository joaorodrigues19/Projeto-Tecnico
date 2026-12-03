package com.desafio.payments.gateway;

/**
 * Falha na comunicação com o gateway de pagamentos, já classificada.
 */
public class GatewayException extends RuntimeException {

    public enum Kind {
        /** Token ausente ou recusado pelo gateway (HTTP 401). */
        AUTHENTICATION,
        /** O gateway recusou os dados enviados (HTTP 400, 413, 422). */
        REJECTED,
        /** Limite de requisições do gateway excedido (HTTP 429). */
        RATE_LIMITED,
        /** Gateway fora do ar, erro 5xx ou timeout. */
        UNAVAILABLE,
        /** O gateway respondeu algo que não conseguimos interpretar. */
        INVALID_RESPONSE
    }

    private final Kind kind;
    private final Integer upstreamStatus;

    public GatewayException(Kind kind, String message, Integer upstreamStatus) {
        super(message);
        this.kind = kind;
        this.upstreamStatus = upstreamStatus;
    }

    public GatewayException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.upstreamStatus = null;
    }

    public Kind getKind() {
        return kind;
    }

    public Integer getUpstreamStatus() {
        return upstreamStatus;
    }

    /** Indica se faz sentido tentar novamente mais tarde. */
    public boolean isRetryable() {
        return kind == Kind.RATE_LIMITED || kind == Kind.UNAVAILABLE;
    }
}
