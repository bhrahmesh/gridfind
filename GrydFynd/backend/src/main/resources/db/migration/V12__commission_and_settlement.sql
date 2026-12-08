-- ============================================================
-- V12: Commission Policies, Snapshots & Settlement Accruals (M9C)
-- ============================================================
-- Adds versioned commission policies, immutable commission
-- snapshots, settlement accruals, and draft/review/approval
-- settlement batches without enabling live bank payouts.
-- ============================================================

-- ── 1. Versioned Commission Policies (Platform Default + Tenant Overrides) ──
CREATE TABLE commission_policies (
    id                         UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                  UUID        REFERENCES tenants(id),
    policy_code                VARCHAR(60) NOT NULL,
    policy_version             INTEGER     NOT NULL DEFAULT 1 CHECK (policy_version > 0),
    rate_basis_points          INTEGER     NOT NULL CHECK (rate_basis_points BETWEEN 0 AND 10000),
    calculation_basis          VARCHAR(40) NOT NULL DEFAULT 'ELIGIBLE_COLLECTED_PAISE',
    applicable_payment_sources VARCHAR(30) NOT NULL DEFAULT 'ONLINE_ONLY'
        CHECK (applicable_payment_sources IN ('ONLINE_ONLY', 'ALL_SOURCES', 'OFFLINE_ONLY')),
    recognition_event          VARCHAR(40) NOT NULL DEFAULT 'ON_CAPTURE'
        CHECK (recognition_event IN ('ON_CAPTURE', 'ON_BOOKING_CONFIRMED', 'ON_BOOKING_COMPLETED')),
    refund_reversal_policy     VARCHAR(40) NOT NULL DEFAULT 'PROPORTIONAL'
        CHECK (refund_reversal_policy IN ('PROPORTIONAL', 'FULL_ONLY', 'NONE')),
    effective_from             TIMESTAMPTZ NOT NULL DEFAULT now(),
    effective_until            TIMESTAMPTZ,
    is_test_fixture            BOOLEAN     NOT NULL DEFAULT FALSE,
    active                     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by_user_id         UUID        REFERENCES users(id),
    created_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_commission_effective_window CHECK (effective_until IS NULL OR effective_until > effective_from)
);

CREATE INDEX idx_commission_policies_lookup
    ON commission_policies (tenant_id, active, effective_from DESC);

CREATE UNIQUE INDEX uq_commission_policy_version
    ON commission_policies (
        COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
        policy_code,
        policy_version
    );

-- Seed illustrative non-commercial default policy fixture for isolated dev/test verification (0% fallback when production approval disabled)
INSERT INTO commission_policies (
    tenant_id, policy_code, policy_version, rate_basis_points,
    calculation_basis, applicable_payment_sources, recognition_event,
    refund_reversal_policy, effective_from, is_test_fixture, active
)
VALUES (
    NULL, 'PLATFORM_ILLUSTRATIVE_DEFAULT', 1, 300,
    'ELIGIBLE_COLLECTED_PAISE', 'ONLINE_ONLY', 'ON_CAPTURE',
    'PROPORTIONAL', TIMESTAMPTZ '2025-01-01 00:00:00+00', TRUE, TRUE
);

-- ── 2. Immutable Commission Snapshots per Payment Record ──────
CREATE TABLE commission_snapshots (
    id                          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id                  UUID        NOT NULL REFERENCES booking_details(id),
    payment_record_id           UUID        NOT NULL UNIQUE REFERENCES payment_records(id),
    tenant_id                   UUID        NOT NULL REFERENCES tenants(id),
    commission_policy_id        UUID        REFERENCES commission_policies(id),
    policy_version              INTEGER     NOT NULL DEFAULT 1,
    rate_basis_points           INTEGER     NOT NULL CHECK (rate_basis_points BETWEEN 0 AND 10000),
    calculation_basis           VARCHAR(40) NOT NULL,
    applicable_payment_sources  VARCHAR(30) NOT NULL,
    eligible_amount_paise       BIGINT      NOT NULL CHECK (eligible_amount_paise >= 0),
    commission_amount_paise     BIGINT      NOT NULL CHECK (commission_amount_paise >= 0),
    recognized_commission_paise BIGINT      NOT NULL DEFAULT 0 CHECK (recognized_commission_paise >= 0),
    reversed_commission_paise   BIGINT      NOT NULL DEFAULT 0 CHECK (reversed_commission_paise >= 0 AND reversed_commission_paise <= recognized_commission_paise),
    status                      VARCHAR(30) NOT NULL DEFAULT 'ESTIMATED'
        CHECK (status IN ('ESTIMATED', 'RECOGNIZED', 'PARTIALLY_REVERSED', 'FULLY_REVERSED', 'NOT_APPLICABLE', 'UNCLASSIFIED')),
    currency                    VARCHAR(3)  NOT NULL DEFAULT 'INR',
    recognition_event           VARCHAR(40) NOT NULL,
    refund_reversal_policy      VARCHAR(40) NOT NULL,
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_commission_snapshots_tenant_booking
    ON commission_snapshots (tenant_id, booking_id, created_at DESC);

-- ── 3. Settlement Batches (Preparation & Approval Only) ───────
CREATE TABLE settlement_batches (
    id                          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    batch_number                VARCHAR(40) NOT NULL UNIQUE,
    tenant_id                   UUID        NOT NULL REFERENCES tenants(id),
    currency                    VARCHAR(3)  NOT NULL DEFAULT 'INR',
    period_start                TIMESTAMPTZ NOT NULL,
    period_end                  TIMESTAMPTZ NOT NULL,
    gross_eligible_amount_paise BIGINT      NOT NULL DEFAULT 0 CHECK (gross_eligible_amount_paise >= 0),
    deductions_paise            BIGINT      NOT NULL DEFAULT 0 CHECK (deductions_paise >= 0),
    net_settlement_amount_paise BIGINT      NOT NULL DEFAULT 0,
    status                      VARCHAR(30) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'UNDER_REVIEW', 'APPROVED', 'CANCELLED')),
    review_notes                TEXT,
    created_by_user_id          UUID        REFERENCES users(id),
    approved_by_user_id         UUID        REFERENCES users(id),
    cancelled_by_user_id        UUID        REFERENCES users(id),
    created_at                  TIMESTAMPTZ NOT NULL DEFAULT now(),
    approved_at                 TIMESTAMPTZ,
    cancelled_at                TIMESTAMPTZ,
    updated_at                  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_settlement_batches_tenant_status
    ON settlement_batches (tenant_id, status, created_at DESC);

-- ── 4. Settlement Accruals (Eligible Platform-Held Obligations) ──
CREATE TABLE settlement_accruals (
    id                        UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id                 UUID        NOT NULL REFERENCES tenants(id),
    booking_id                UUID        NOT NULL REFERENCES booking_details(id),
    payment_record_id         UUID        NOT NULL UNIQUE REFERENCES payment_records(id),
    ledger_transaction_id     UUID        REFERENCES ledger_transactions(id),
    currency                  VARCHAR(3)  NOT NULL DEFAULT 'INR',
    gross_amount_paise        BIGINT      NOT NULL CHECK (gross_amount_paise >= 0),
    commission_deducted_paise BIGINT      NOT NULL DEFAULT 0 CHECK (commission_deducted_paise >= 0),
    refund_deducted_paise     BIGINT      NOT NULL DEFAULT 0 CHECK (refund_deducted_paise >= 0),
    net_accrual_paise         BIGINT      NOT NULL,
    eligibility_status        VARCHAR(30) NOT NULL DEFAULT 'PENDING_ELIGIBILITY'
        CHECK (eligibility_status IN ('PENDING_ELIGIBILITY', 'ELIGIBLE', 'IN_BATCH', 'APPROVED_BATCH', 'HOLD_DISPUTE', 'NOT_SETTLEABLE')),
    eligibility_reason        TEXT,
    eligible_at               TIMESTAMPTZ,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_settlement_accruals_tenant_status
    ON settlement_accruals (tenant_id, eligibility_status, created_at ASC);

-- ── 5. Settlement Batch Line Items (Unique Active Allocation) ──
CREATE TABLE settlement_batch_items (
    id                    UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    settlement_batch_id   UUID        NOT NULL REFERENCES settlement_batches(id),
    settlement_accrual_id UUID        NOT NULL REFERENCES settlement_accruals(id),
    tenant_id             UUID        NOT NULL REFERENCES tenants(id),
    allocated_net_paise   BIGINT      NOT NULL,
    currency              VARCHAR(3)  NOT NULL DEFAULT 'INR',
    active                BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_active_settlement_accrual_item
    ON settlement_batch_items (settlement_accrual_id)
    WHERE active = TRUE;

CREATE INDEX idx_settlement_batch_items_batch
    ON settlement_batch_items (settlement_batch_id, active);
