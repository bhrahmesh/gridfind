-- ============================================================
-- V5: Booking Details, Idempotency Records & Reservation Audit
-- ============================================================
-- Phase 5 — Booking Engine, Reservation Lifecycle & Concurrency
-- Control. Adds business metadata for bookings, persistent
-- idempotency for hold creation, and an audit trail for every
-- reservation state transition.
-- ============================================================

-- ── 1. booking_details ───────────────────────────────────────
-- Business metadata layer on top of the authoritative
-- inventory_reservations table.  One-to-one with reservation.
CREATE TABLE booking_details (
    id                  UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    reservation_id      UUID        NOT NULL UNIQUE REFERENCES inventory_reservations(id),
    tenant_id           UUID        NOT NULL REFERENCES tenants(id),
    customer_id         UUID        NOT NULL REFERENCES users(id),
    booking_reference   VARCHAR(20) NOT NULL UNIQUE,
    booking_source      VARCHAR(30) NOT NULL DEFAULT 'CUSTOMER_APP',
    currency            VARCHAR(3)  NOT NULL DEFAULT 'INR',
    price_snapshot_paise INTEGER    NOT NULL,
    pricing_rule_id     UUID        REFERENCES pricing_rules(id),
    confirmed_at        TIMESTAMPTZ,
    cancelled_at        TIMESTAMPTZ,
    cancellation_reason TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_booking_customer   ON booking_details (customer_id, created_at DESC);
CREATE INDEX idx_booking_tenant     ON booking_details (tenant_id, created_at DESC);
CREATE INDEX idx_booking_reference  ON booking_details (booking_reference);

-- ── 2. idempotency_records ───────────────────────────────────
-- Guarantees that retried hold-creation requests with the same
-- Idempotency-Key return the original result, not a new hold.
CREATE TABLE idempotency_records (
    id                   UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id              UUID         NOT NULL REFERENCES users(id),
    operation            VARCHAR(50)  NOT NULL,
    idempotency_key      VARCHAR(100) NOT NULL,
    request_fingerprint  VARCHAR(64)  NOT NULL,
    result_resource_id   UUID,
    response_status_code INTEGER,
    response_body        TEXT,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at           TIMESTAMPTZ  NOT NULL,

    CONSTRAINT uq_idempotency UNIQUE (user_id, operation, idempotency_key)
);

CREATE INDEX idx_idempotency_expires
    ON idempotency_records (expires_at)
    WHERE response_body IS NOT NULL;

-- ── 3. reservation_audit_events ──────────────────────────────
-- Immutable log of every state transition on a reservation.
CREATE TABLE reservation_audit_events (
    id                UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    reservation_id    UUID        NOT NULL REFERENCES inventory_reservations(id),
    previous_status   VARCHAR(30),
    new_status        VARCHAR(30) NOT NULL,
    actor_user_id     UUID        REFERENCES users(id),
    actor_type        VARCHAR(20) NOT NULL DEFAULT 'USER',
    reason            TEXT,
    correlation_id    VARCHAR(100),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_reservation
    ON reservation_audit_events (reservation_id, created_at);

-- ── 4. Partial index for expiring held reservations ──────────
-- Speeds up the scheduled expiry sweep query.
CREATE INDEX idx_inv_res_held_expires
    ON inventory_reservations (expires_at)
    WHERE reservation_status = 'HELD' AND expires_at IS NOT NULL;

-- ── 5. Index for customer reservation lookups ────────────────
CREATE INDEX idx_inv_res_created_by
    ON inventory_reservations (created_by, created_at DESC)
    WHERE created_by IS NOT NULL;

COMMENT ON TABLE booking_details IS
    'Business metadata for bookings. One-to-one with inventory_reservations.';
COMMENT ON TABLE idempotency_records IS
    'Persistent idempotency keys for booking hold creation.';
COMMENT ON TABLE reservation_audit_events IS
    'Immutable audit trail for reservation state transitions.';
