CREATE TABLE payments (
    id                 UUID           NOT NULL PRIMARY KEY,
    gateway_payment_id VARCHAR(100),
    amount             NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    currency           VARCHAR(3)     NOT NULL,
    method             VARCHAR(20)    NOT NULL,
    status             VARCHAR(20)    NOT NULL,
    description        VARCHAR(255),
    customer_name      VARCHAR(120)   NOT NULL,
    customer_email     VARCHAR(160)   NOT NULL,
    order_reference    VARCHAR(64),
    pix_code           VARCHAR(1000),
    failure_reason     VARCHAR(255),
    idempotency_key    VARCHAR(100),
    request_hash       VARCHAR(64),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    version            BIGINT         NOT NULL,
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_payments_status ON payments (status);
CREATE INDEX idx_payments_created_at ON payments (created_at);
CREATE INDEX idx_payments_gateway_payment_id ON payments (gateway_payment_id);

CREATE TABLE payment_status_history (
    id          UUID         NOT NULL PRIMARY KEY,
    payment_id  UUID         NOT NULL REFERENCES payments (id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status   VARCHAR(20)  NOT NULL,
    reason      VARCHAR(255),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_payment_status_history_payment_id ON payment_status_history (payment_id);
