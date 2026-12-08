-- ============================================================
-- V10: Refunds, Payment Reconciliation, Policy Snapshots & Recovery (M9B)
-- ============================================================
-- Preserves V1-V9 immutably. Extends M9A payment_records,
-- payment_compensations, and booking_details compatibly.
-- Adds cancellation_policies, booking_cancellation_policy_snapshots,
-- payment_corrections, refund_request_groups, refunds, refund_audit_events,
-- reconciliation_work (SKIP LOCKED queue), and reconciliation_cases.
-- ============================================================

-- ── 1. Booking cancellation attribution metadata ─────────────
ALTER TABLE booking_details
    ADD COLUMN cancellation_reason_code VARCHAR(50),
    ADD COLUMN cancelled_by_user_id     UUID REFERENCES users(id);

-- ── 2. Extend payment_compensations for refund tracking ───────
ALTER TABLE payment_compensations
    ADD COLUMN refund_id        UUID,
    ADD COLUMN resolved_at      TIMESTAMPTZ,
    ADD COLUMN resolution_notes TEXT;

-- ── 3. Cancellation policy configurations (tenant-scoped) ────
CREATE TABLE cancellation_policies (
    id                        UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                 UUID        NOT NULL UNIQUE REFERENCES tenants(id),
    policy_name               VARCHAR(100) NOT NULL DEFAULT 'Default Cancellation Policy',
    version                   INTEGER     NOT NULL DEFAULT 1 CHECK (version > 0),
    tier1_min_hours           INTEGER     NOT NULL DEFAULT 48 CHECK (tier1_min_hours > 0),
    tier1_refund_bps          INTEGER     NOT NULL DEFAULT 10000 CHECK (tier1_refund_bps BETWEEN 0 AND 10000),
    tier2_min_hours           INTEGER     NOT NULL DEFAULT 24 CHECK (tier2_min_hours >= 0),
    tier2_refund_bps          INTEGER     NOT NULL DEFAULT 5000 CHECK (tier2_refund_bps BETWEEN 0 AND 10000),
    tier3_refund_bps          INTEGER     NOT NULL DEFAULT 0 CHECK (tier3_refund_bps BETWEEN 0 AND 10000),
    venue_forced_refund_bps   INTEGER     NOT NULL DEFAULT 10000 CHECK (venue_forced_refund_bps BETWEEN 0 AND 10000),
    calculation_basis         VARCHAR(30) NOT NULL DEFAULT 'COLLECTED_PERCENT',
    allocation_strategy       VARCHAR(40) NOT NULL DEFAULT 'GATEWAY_FIRST_MOST_RECENT',
    effective_from            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by_user_id        UUID        REFERENCES users(id),
    created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_cancel_policy_tier_order CHECK (tier1_min_hours > tier2_min_hours),
    CONSTRAINT chk_cancel_policy_bps_monotonic CHECK (tier1_refund_bps >= tier2_refund_bps AND tier2_refund_bps >= tier3_refund_bps)
);

-- ── 4. Immutable booking cancellation policy snapshots ────────
CREATE TABLE booking_cancellation_policy_snapshots (
    id                      UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id              UUID        NOT NULL UNIQUE REFERENCES booking_details(id),
    tenant_id               UUID        NOT NULL REFERENCES tenants(id),
    source_policy_id        UUID        REFERENCES cancellation_policies(id),
    policy_version          INTEGER     NOT NULL DEFAULT 1,
    tier1_min_hours         INTEGER     NOT NULL,
    tier1_refund_bps        INTEGER     NOT NULL CHECK (tier1_refund_bps BETWEEN 0 AND 10000),
    tier2_min_hours         INTEGER     NOT NULL,
    tier2_refund_bps        INTEGER     NOT NULL CHECK (tier2_refund_bps BETWEEN 0 AND 10000),
    tier3_refund_bps        INTEGER     NOT NULL CHECK (tier3_refund_bps BETWEEN 0 AND 10000),
    venue_forced_refund_bps INTEGER     NOT NULL CHECK (venue_forced_refund_bps BETWEEN 0 AND 10000),
    calculation_basis       VARCHAR(30) NOT NULL,
    allocation_strategy     VARCHAR(40) NOT NULL,
    price_snapshot_paise    INTEGER     NOT NULL CHECK (price_snapshot_paise >= 0),
    policy_effective_at     TIMESTAMPTZ NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ── 5. Immutable accounting payment corrections (staff offline errors) ──
CREATE TABLE payment_corrections (
    id                      UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id               UUID        NOT NULL REFERENCES tenants(id),
    booking_id              UUID        NOT NULL REFERENCES booking_details(id),
    payment_record_id       UUID        NOT NULL REFERENCES payment_records(id),
    correction_type         VARCHAR(40) NOT NULL,
    original_recorded_paise INTEGER     NOT NULL CHECK (original_recorded_paise > 0),
    correction_delta_paise  INTEGER     NOT NULL CHECK (correction_delta_paise > 0 AND correction_delta_paise <= original_recorded_paise),
    currency                VARCHAR(3)  NOT NULL DEFAULT 'INR',
    reason                  TEXT        NOT NULL,
    corrected_by_user_id    UUID        NOT NULL REFERENCES users(id),
    idempotency_key         VARCHAR(100) NOT NULL,
    correlation_id          VARCHAR(100),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_payment_corrections_idem UNIQUE (payment_record_id, idempotency_key)
);

CREATE INDEX idx_payment_corrections_record
    ON payment_corrections (payment_record_id, created_at ASC);

CREATE INDEX idx_payment_corrections_booking
    ON payment_corrections (booking_id, created_at ASC);

-- ── 6. Refund request groups (one event allocating across N payments) ──
CREATE TABLE refund_request_groups (
    id                      UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id               UUID        NOT NULL REFERENCES tenants(id),
    booking_id              UUID        NOT NULL REFERENCES booking_details(id),
    trigger_type            VARCHAR(40) NOT NULL,
    policy_snapshot_id      UUID        REFERENCES booking_cancellation_policy_snapshots(id),
    booking_value_paise     INTEGER     NOT NULL CHECK (booking_value_paise >= 0),
    valid_collected_paise   INTEGER     NOT NULL CHECK (valid_collected_paise >= 0),
    total_refund_paise      INTEGER     NOT NULL CHECK (total_refund_paise >= 0),
    cancellation_charge_paise INTEGER   NOT NULL DEFAULT 0 CHECK (cancellation_charge_paise >= 0),
    applied_refund_bps      INTEGER     NOT NULL CHECK (applied_refund_bps BETWEEN 0 AND 10000),
    reason_code             VARCHAR(50) NOT NULL,
    reason_text             TEXT,
    requested_by_user_id    UUID        REFERENCES users(id),
    idempotency_key         VARCHAR(100),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_refund_group_booking_idem
    ON refund_request_groups (booking_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

-- ── 7. Payment-level Refunds table (state machine + dispatch leases) ──
CREATE TABLE refunds (
    id                       UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    refund_reference         VARCHAR(30) NOT NULL UNIQUE,
    tenant_id                UUID        NOT NULL REFERENCES tenants(id),
    booking_id               UUID        NOT NULL REFERENCES booking_details(id),
    payment_record_id        UUID        NOT NULL REFERENCES payment_records(id),
    refund_request_group_id  UUID        REFERENCES refund_request_groups(id),
    compensation_id          UUID        REFERENCES payment_compensations(id),
    amount_paise             INTEGER     NOT NULL CHECK (amount_paise > 0),
    currency                 VARCHAR(3)  NOT NULL DEFAULT 'INR',
    refund_method            VARCHAR(30) NOT NULL,
    verification_type        VARCHAR(30) NOT NULL,
    refund_status            VARCHAR(30) NOT NULL DEFAULT 'REQUESTED',
    refund_reason            VARCHAR(50) NOT NULL,
    refund_notes             TEXT,
    gateway_provider         VARCHAR(30),
    gateway_refund_id        VARCHAR(100),
    external_transaction_ref VARCHAR(100),
    correlation_reference    VARCHAR(100),
    requested_by_user_id     UUID        REFERENCES users(id),
    requested_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at             TIMESTAMPTZ,
    failure_code             VARCHAR(100),
    failure_reason           TEXT,
    idempotency_key          VARCHAR(100),
    retry_count              INTEGER     NOT NULL DEFAULT 0,
    next_retry_at            TIMESTAMPTZ,
    claim_owner              VARCHAR(100),
    claim_token              UUID,
    lease_expires_at         TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE payment_compensations
    ADD CONSTRAINT fk_payment_compensations_refund
    FOREIGN KEY (refund_id) REFERENCES refunds(id);

CREATE UNIQUE INDEX uq_refunds_gateway_refund
    ON refunds (gateway_provider, gateway_refund_id)
    WHERE gateway_provider IS NOT NULL AND gateway_refund_id IS NOT NULL;

CREATE UNIQUE INDEX uq_refunds_payment_idempotency
    ON refunds (payment_record_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE UNIQUE INDEX uq_refunds_compensation
    ON refunds (compensation_id)
    WHERE compensation_id IS NOT NULL AND refund_status <> 'FAILED';

CREATE INDEX idx_refunds_booking
    ON refunds (booking_id, created_at ASC);

CREATE INDEX idx_refunds_payment_record
    ON refunds (payment_record_id, refund_status);

CREATE INDEX idx_refunds_tenant_status
    ON refunds (tenant_id, refund_status, created_at DESC);

CREATE INDEX idx_refunds_dispatch
    ON refunds (refund_status, next_retry_at, lease_expires_at)
    WHERE refund_status IN ('REQUESTED', 'PROCESSING', 'RECONCILIATION_REQUIRED');

-- ── 8. Immutable refund state audit events ────────────────────
CREATE TABLE refund_audit_events (
    id              UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    refund_id       UUID        NOT NULL REFERENCES refunds(id),
    previous_status VARCHAR(30),
    new_status      VARCHAR(30) NOT NULL,
    actor_user_id   UUID        REFERENCES users(id),
    actor_type      VARCHAR(20) NOT NULL DEFAULT 'SYSTEM',
    amount_paise    INTEGER     NOT NULL,
    reason          TEXT,
    correlation_id  VARCHAR(100),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_refund_audit_refund
    ON refund_audit_events (refund_id, created_at ASC);

-- ── 9. Persistent reconciliation work queue (FOR UPDATE SKIP LOCKED) ──
CREATE TABLE reconciliation_work (
    id                 UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    work_type          VARCHAR(50) NOT NULL,
    resource_id        UUID        NOT NULL,
    tenant_id          UUID        NOT NULL REFERENCES tenants(id),
    booking_id         UUID        REFERENCES booking_details(id),
    status             VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    attempt_count      INTEGER     NOT NULL DEFAULT 0,
    max_attempts       INTEGER     NOT NULL DEFAULT 10,
    next_attempt_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_owner        VARCHAR(100),
    claim_token        UUID,
    lease_expires_at   TIMESTAMPTZ,
    last_error_code    VARCHAR(100),
    last_error_message TEXT,
    last_attempt_at    TIMESTAMPTZ,
    resolved_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_reconciliation_active_work
    ON reconciliation_work (work_type, resource_id)
    WHERE status IN ('PENDING', 'PROCESSING', 'MANUAL_REVIEW');

CREATE INDEX idx_reconciliation_work_claim
    ON reconciliation_work (next_attempt_at, id)
    WHERE status IN ('PENDING', 'PROCESSING');

-- ── 10. Manual Financial Review Cases Queue ─────────────────
CREATE TABLE reconciliation_cases (
    id                       UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    case_number              VARCHAR(30) NOT NULL UNIQUE,
    tenant_id                UUID        NOT NULL REFERENCES tenants(id),
    booking_id               UUID        REFERENCES booking_details(id),
    payment_attempt_id       UUID        REFERENCES payment_attempts(id),
    payment_record_id        UUID        REFERENCES payment_records(id),
    refund_id                UUID        REFERENCES refunds(id),
    webhook_event_id         UUID        REFERENCES webhook_events(id),
    reconciliation_work_id   UUID        REFERENCES reconciliation_work(id),
    case_type                VARCHAR(50) NOT NULL,
    status                   VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    attempt_count            INTEGER     NOT NULL DEFAULT 0,
    last_attempted_at        TIMESTAMPTZ,
    sanitized_failure_reason TEXT,
    assigned_reviewer_id     UUID        REFERENCES users(id),
    resolution_notes         TEXT,
    resolved_by_user_id      UUID        REFERENCES users(id),
    resolved_at              TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_reconciliation_cases_status_tenant
    ON reconciliation_cases (status, tenant_id, created_at DESC);

CREATE UNIQUE INDEX uq_open_case_by_work
    ON reconciliation_cases (reconciliation_work_id)
    WHERE reconciliation_work_id IS NOT NULL AND status IN ('OPEN', 'IN_REVIEW', 'RECONCILIATION_REQUESTED');

COMMENT ON TABLE refunds IS
    'Payment-record-allocated refunds with explicit state machine, lease claims, and provider/staff distinction.';
COMMENT ON TABLE payment_corrections IS
    'Immutable downward corrections for erroneous staff offline records without altering original payment_records or fabricating refunds.';
COMMENT ON TABLE reconciliation_work IS
    'Durable lease-claimed background recovery queue for unresolved payments, webhooks, refunds, and late-payment compensations.';
COMMENT ON TABLE reconciliation_cases IS
    'Restricted manual financial review queue for ambiguous or retry-exhausted gateway discrepancies.';
