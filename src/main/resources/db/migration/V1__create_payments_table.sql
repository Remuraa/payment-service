CREATE TABLE payments
(
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id            BIGINT         NOT NULL,
    customer_id         BIGINT         NOT NULL,
    amount              DECIMAL(15, 2) NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    gateway_reference   VARCHAR(100)   NULL,
    decline_reason      VARCHAR(255)   NULL,
    -- retentativas: ficam no banco para sobreviver a um restart
    attempts            INT            NOT NULL DEFAULT 0,
    next_attempt_at     DATETIME(6)    NULL,     -- NULL: nada a fazer no gateway
    locked_until        DATETIME(6)    NULL,     -- reserva (lease) de um worker
    last_error          VARCHAR(1000)  NULL,
    needs_review        BOOLEAN        NOT NULL DEFAULT FALSE,
    cancel_requested_at DATETIME(6)    NULL,
    version             BIGINT         NOT NULL DEFAULT 0,
    created_at          DATETIME(6)    NOT NULL,
    updated_at          DATETIME(6)    NOT NULL,
    -- um pagamento por pedido: última barreira contra cobrança dupla
    CONSTRAINT uk_payments_order_id UNIQUE (order_id),
    CONSTRAINT chk_payments_amount CHECK (amount > 0),
    INDEX idx_payments_due (next_attempt_at)
) ENGINE = InnoDB;
