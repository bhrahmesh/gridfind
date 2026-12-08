-- ============================================================
-- V8: Assisted Bookings, Guest Customers & Offline Payments
-- ============================================================
-- Milestone 8 — Enables Staff POS & Multi-Channel Assisted
-- Bookings (WALK_IN, PHONE, WHATSAPP, OWNER_CREATED, EXTERNAL)
-- using the single authoritative inventory_reservations table.
--
-- Key changes:
--   1. booking_details.customer_id becomes nullable for guest bookings
--      without creating shadow user accounts.
--   2. Captures customer name/phone/email snapshots, created_by_user_id,
--      operational notes, and external platform reference metadata.
--   3. Adds minimal M9-compatible payment_records table for CASH and
--      UPI_OFFLINE staff-recorded payments (no gateway fabrication).
--   4. Adds optional staff_ground_assignments and offline payment
--      collection permission flag on tenant_memberships.
-- ============================================================

-- ── 1. booking_details guest & multi-channel extensions ──────
ALTER TABLE booking_details
    ALTER COLUMN customer_id DROP NOT NULL;

ALTER TABLE booking_details
    ADD COLUMN customer_name              VARCHAR(255),
    ADD COLUMN customer_phone             VARCHAR(20),
    ADD COLUMN customer_email             VARCHAR(255),
    ADD COLUMN created_by_user_id         UUID REFERENCES users(id),
    ADD COLUMN operational_notes          TEXT,
    ADD COLUMN external_platform_name     VARCHAR(100),
    ADD COLUMN external_booking_reference VARCHAR(100);

-- Safely backfill customer snapshots and creator from existing records where available
-- (Never invents missing fields or mutates null customer links.)
UPDATE booking_details bd
SET customer_name  = COALESCE(bd.customer_name, u.full_name),
    customer_phone = COALESCE(bd.customer_phone, u.phone),
    customer_email = COALESCE(bd.customer_email, u.email)
FROM users u
WHERE bd.customer_id = u.id
  AND (bd.customer_name IS NULL OR bd.customer_phone IS NULL OR bd.customer_email IS NULL);

UPDATE booking_details bd
SET created_by_user_id = r.created_by
FROM inventory_reservations r
WHERE bd.reservation_id = r.id
  AND bd.created_by_user_id IS NULL
  AND r.created_by IS NOT NULL;

-- Drop old unconstrained customer index if desired, preserve query perf cleanly for nullable customer_id
CREATE INDEX idx_booking_created_by
    ON booking_details (created_by_user_id, created_at DESC)
    WHERE created_by_user_id IS NOT NULL;

CREATE INDEX idx_booking_tenant_source
    ON booking_details (tenant_id, booking_source, created_at DESC);

-- Prevent accidental duplicate manual external bookings within tenant + platform scope
CREATE UNIQUE INDEX uq_booking_external_ref_tenant
    ON booking_details (tenant_id, LOWER(external_platform_name), LOWER(external_booking_reference))
    WHERE booking_source = 'EXTERNAL'
      AND external_platform_name IS NOT NULL
      AND external_booking_reference IS NOT NULL;

-- Expand idempotency operation column headroom for scoped keys
ALTER TABLE idempotency_records
    ALTER COLUMN operation TYPE VARCHAR(100);

-- ── 2. Staff permissions & ground-level scoping ───────────────
ALTER TABLE tenant_memberships
    ADD COLUMN can_collect_offline_payments BOOLEAN NOT NULL DEFAULT FALSE;

-- Owners and managers can always collect offline payments; ground staff requires explicit authorization
UPDATE tenant_memberships
SET can_collect_offline_payments = TRUE
WHERE role IN ('VENUE_OWNER', 'VENUE_MANAGER');

CREATE TABLE staff_ground_assignments (
    id            UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    membership_id UUID        NOT NULL REFERENCES tenant_memberships(id) ON DELETE CASCADE,
    ground_id     UUID        NOT NULL REFERENCES grounds(id) ON DELETE CASCADE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_staff_ground_assignment UNIQUE (membership_id, ground_id)
);

CREATE INDEX idx_staff_ground_assignments_membership
    ON staff_ground_assignments (membership_id);

-- ── 3. Offline payment records (compatible with M9 ledger/gateway) ──
CREATE TABLE payment_records (
    id                       UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    booking_id               UUID        NOT NULL REFERENCES booking_details(id),
    tenant_id                UUID        NOT NULL REFERENCES tenants(id),
    amount_paise             INTEGER     NOT NULL CHECK (amount_paise > 0),
    currency                 VARCHAR(3)  NOT NULL DEFAULT 'INR',
    payment_method           VARCHAR(30) NOT NULL,
    verification_type        VARCHAR(30) NOT NULL DEFAULT 'STAFF_RECORDED',
    payment_record_status    VARCHAR(30) NOT NULL DEFAULT 'RECORDED',
    external_transaction_ref VARCHAR(100),
    notes                    TEXT,
    recorded_by_user_id      UUID        NOT NULL REFERENCES users(id),
    received_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    idempotency_key          VARCHAR(100),
    correlation_id           VARCHAR(100),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_payment_records_booking
    ON payment_records (booking_id, created_at ASC);

CREATE INDEX idx_payment_records_tenant_received
    ON payment_records (tenant_id, received_at DESC);

CREATE INDEX idx_payment_records_recorder
    ON payment_records (recorded_by_user_id, created_at DESC);

CREATE UNIQUE INDEX uq_payment_record_idempotency
    ON payment_records (booking_id, recorded_by_user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

COMMENT ON TABLE payment_records IS
    'Immutable financial payment entries. M8 stores staff-recorded CASH and UPI_OFFLINE entries without gateway fabrication.';
COMMENT ON COLUMN booking_details.customer_id IS
    'Nullable FK to users for registered customers; NULL for unregistered walk-in/phone/WhatsApp guest bookings.';
