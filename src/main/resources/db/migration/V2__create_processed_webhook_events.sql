CREATE TABLE processed_webhook_events (
    id                 UUID         NOT NULL PRIMARY KEY,
    event_id           VARCHAR(100) NOT NULL,
    event_type         VARCHAR(60),
    gateway_payment_id VARCHAR(100),
    result             VARCHAR(20)  NOT NULL,
    received_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_processed_webhook_events_event_id UNIQUE (event_id)
);
