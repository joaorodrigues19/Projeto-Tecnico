package com.desafio.payments.gateway;

public class GatewayException extends RuntimeException {

    public enum Kind {
        AUTHENTICATION,
        REJECTED,
        RATE_LIMITED,
        UNAVAILABLE,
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

    public boolean isRetryable() {
        return kind == Kind.RATE_LIMITED || kind == Kind.UNAVAILABLE;
    }
}
