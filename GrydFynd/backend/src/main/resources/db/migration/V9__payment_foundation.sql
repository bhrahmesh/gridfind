-- ============================================================
-- V9: Payment Foundation & Razorpay Gateway Integration (M9A)
-- ============================================================
-- Extends existing M8 payment_records compatibly without
-- modifying M1-V8 or fabricating gateway classifications for
-- historical STAFF_RECORDED CASH / UPI_OFFLINE entries.
-- Adds payment_attempts, webhook_events, payment_compensations,
-- tenant_billing_configs, and bounded PAYMENT_PENDING deadlines.
-- ============================================================

-- ── 1. Bounded payment deadlines on inventory_reservations ───
ALTER TABLE inventory_reservations
    ADD COLUMN original_expires_at TIMESTAMPTZ,
    ADD COLUMN payment_deadline_at TIMESTAMPTZ;

UPDATE inventory_reservations
SET original_expires_at = expires_at
WHERE expires_at IS NOT NULL
  AND original_expires_at IS NULL;

CREATE INDEX idx_inv_res_payment_pending_expires
    ON inventory_reservations (expires_at)
    WHERE reservation_status IN ('HELD', 'PAYMENT_PENDING') AND expires_at IS NOT NULL;

-- ── 2. Non-blocking payment outcome on booking_details ───────
ALTER TABLE booking_details
    ADD COLUMN payment_outcome VARCHAR(40) NOT NULL DEFAULT 'NONE';

UPDATE booking_details bd
SET payment_outcome = 'CAPTURED'
WHERE EXISTS (
    SELECT 1
    FROM payment_records pr
    WHERE pr.booking_id = bd.id
      AND pr.payment_record_status = 'RECORDED'
);

-- ── 3. Payment attempts (lifecycle + crash recovery) ─────────
CREATE TABLE payment_attempts (
    id                 UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id         UUID        NOT NULL REFERENCES booking_details(id),
    reservation_id     UUID        NOT NULL REFERENCES inventory_reservations(id),
    tenant_id          UUID        NOT NULL REFERENCES tenants(id),
    customer_user_id   UUID        REFERENCES users(id),
    gateway_name       VARCHAR(30) NOT NULL,
    is_simulated       BOOLEAN     NOT NULL DEFAULT FALSE,
    attempt_number     INTEGER     NOT NULL DEFAULT 1 CHECK (attempt_number > 0),
    amount_paise       INTEGER     NOT NULL CHECK (amount_paise > 0),
    currency           VARCHAR(3)  NOT NULL DEFAULT 'INR',
    payment_type       VARCHAR(30) NOT NULL DEFAULT 'FULL',
    status             VARCHAR(30) NOT NULL DEFAULT 'CREATED',
    gateway_order_id   VARCHAR(100),
    gateway_payment_id VARCHAR(100),
    gateway_signature  VARCHAR(255),
    idempotency_key    VARCHAR(100) NOT NULL,
    correlation_id     VARCHAR(100),
    failure_code       VARCHAR(100),
    failure_reason     TEXT,
    last_verified_at   TIMESTAMPTZ,
    next_recovery_at   TIMESTAMPTZ,
    recovery_attempts  INTEGER     NOT NULL DEFAULT 0,
    expires_at         TIMESTAMPTZ,
    initiated_at       TIMESTAMPTZ,
    captured_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_payment_attempts_idempotency UNIQUE (booking_id, idempotency_key)
);

CREATE UNIQUE INDEX uq_payment_attempts_gateway_order
    ON payment_attempts (gateway_name, gateway_order_id)
    WHERE gateway_order_id IS NOT NULL;

CREATE UNIQUE INDEX uq_payment_attempts_gateway_payment
    ON payment_attempts (gateway_name, gateway_payment_id)
    WHERE gateway_payment_id IS NOT NULL;

CREATE INDEX idx_payment_attempts_booking
    ON payment_attempts (booking_id, created_at DESC);

CREATE INDEX idx_payment_attempts_recoverable
    ON payment_attempts (status, next_recovery_at)
    WHERE status IN ('CREATED', 'ORDER_CREATED', 'PENDING', 'AUTHORIZED', 'AMBIGUOUS');

-- ── 4. Extend existing payment_records compatibly ────────────
ALTER TABLE payment_records
    ALTER COLUMN recorded_by_user_id DROP NOT NULL;

ALTER TABLE payment_records
    ADD COLUMN payment_attempt_id UUID REFERENCES payment_attempts(id),
    ADD COLUMN gateway_name       VARCHAR(30),
    ADD COLUMN gateway_order_id   VARCHAR(100),
    ADD COLUMN gateway_payment_id VARCHAR(100),
    ADD COLUMN gateway_method     VARCHAR(50),
    ADD COLUMN captured_at        TIMESTAMPTZ,
    ADD COLUMN is_late_capture    BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN metadata_json      TEXT;

CREATE UNIQUE INDEX uq_payment_records_attempt
    ON payment_records (payment_attempt_id)
    WHERE payment_attempt_id IS NOT NULL;

CREATE UNIQUE INDEX uq_payment_records_gateway_payment
    ON payment_records (gateway_name, gateway_payment_id)
    WHERE gateway_name IS NOT NULL AND gateway_payment_id IS NOT NULL;

ALTER TABLE payment_records
    ADD CONSTRAINT chk_payment_record_verification_consistency CHECK (
        (verification_type = 'STAFF_RECORDED' AND gateway_payment_id IS NULL)
        OR verification_type IN ('GATEWAY_VERIFIED', 'SIMULATED_DEV')
    );

-- ── 5. Persistent webhook inbox (idempotent + crash-safe) ────
CREATE TABLE webhook_events (
    id                 UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    gateway_name       VARCHAR(30)  NOT NULL DEFAULT 'RAZORPAY',
    provider_event_id  VARCHAR(150),
    dedup_key          VARCHAR(200) NOT NULL,
    event_type         VARCHAR(100) NOT NULL,
    gateway_order_id   VARCHAR(100),
    gateway_payment_id VARCHAR(100),
    payload_sha256     VARCHAR(64)  NOT NULL,
    sanitized_payload  TEXT         NOT NULL,
    signature_verified BOOLEAN      NOT NULL DEFAULT FALSE,
    status             VARCHAR(30)  NOT NULL DEFAULT 'RECEIVED',
    retry_count        INTEGER      NOT NULL DEFAULT 0,
    max_retries        INTEGER      NOT NULL DEFAULT 5,
    next_retry_at      TIMESTAMPTZ,
    last_error         TEXT,
    received_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at       TIMESTAMPTZ,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_webhook_events_dedup UNIQUE (gateway_name, dedup_key)
);

CREATE UNIQUE INDEX uq_webhook_events_provider_event
    ON webhook_events (gateway_name, provider_event_id)
    WHERE provider_event_id IS NOT NULL;

CREATE INDEX idx_webhook_events_pending
    ON webhook_events (status, next_retry_at, received_at)
    WHERE status IN ('RECEIVED', 'FAILED');

-- ── 6. Durable compensation requirements (M9B handoff) ───────
CREATE TABLE payment_compensations (
    id                UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id        UUID        NOT NULL REFERENCES booking_details(id),
    reservation_id    UUID        NOT NULL REFERENCES inventory_reservations(id),
    tenant_id         UUID        NOT NULL REFERENCES tenants(id),
    payment_record_id UUID        NOT NULL REFERENCES payment_records(id),
    payment_attempt_id UUID       REFERENCES payment_attempts(id),
    compensation_type VARCHAR(50) NOT NULL,
    amount_paise      INTEGER     NOT NULL CHECK (amount_paise > 0),
    currency          VARCHAR(3)  NOT NULL DEFAULT 'INR',
    status            VARCHAR(30) NOT NULL DEFAULT 'REQUIRED',
    reason            TEXT        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_payment_compensations_record UNIQUE (payment_record_id)
);

CREATE INDEX idx_payment_compensations_status
    ON payment_compensations (status, tenant_id, created_at);

-- ── 7. Dedicated tenant billing config foundation ────────────
CREATE TABLE tenant_billing_configs (
    id                                    UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                             UUID        NOT NULL UNIQUE REFERENCES tenants(id),
    commission_bps                        INTEGER     NOT NULL DEFAULT 300 CHECK (commission_bps >= 0 AND commission_bps <= 10000),
    advance_payment_required              BOOLEAN     NOT NULL DEFAULT TRUE,
    advance_payment_percent               INTEGER     NOT NULL DEFAULT 100 CHECK (advance_payment_percent > 0 AND advance_payment_percent <= 100),
    hold_duration_minutes                 INTEGER     NOT NULL DEFAULT 10 CHECK (hold_duration_minutes > 0),
    max_payment_pending_extension_minutes INTEGER     NOT NULL DEFAULT 5 CHECK (max_payment_pending_extension_minutes >= 0),
    cancel_policy_48h_pct                 INTEGER     NOT NULL DEFAULT 100 CHECK (cancel_policy_48h_pct BETWEEN 0 AND 100),
    cancel_policy_24h_pct                 INTEGER     NOT NULL DEFAULT 50 CHECK (cancel_policy_24h_pct BETWEEN 0 AND 100),
    cancel_policy_lt24h_pct               INTEGER     NOT NULL DEFAULT 0 CHECK (cancel_policy_lt24h_pct BETWEEN 0 AND 100),
    tax_enabled                           BOOLEAN     NOT NULL DEFAULT FALSE,
    receipt_prefix                        VARCHAR(20) NOT NULL DEFAULT 'RCPT',
    created_at                            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                            TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE payment_attempts IS
    'Authoritative gateway payment attempt log supporting idempotency, bounded timeouts, and restart recovery.';
COMMENT ON TABLE webhook_events IS
    'Persistent verified webhook inbox guaranteeing idempotent execution and out-of-order protection.';
COMMENT ON TABLE payment_compensations IS
    'Durable refund/compensation queue created when captured payments conflict with EXPIRED, CANCELLED, or already-paid bookings.';
