-- ============================================================
-- V4: Inventory Reservations & Slot Configuration
-- ============================================================
-- Adds slot_duration_minutes to grounds and creates the
-- authoritative inventory_reservations table with a GiST
-- exclusion constraint to prevent double-bookings.
-- btree_gist extension is already enabled in V1.
-- ============================================================

-- ── 1. Slot duration config on grounds ───────────────────────
ALTER TABLE grounds
    ADD COLUMN slot_duration_minutes INTEGER NOT NULL DEFAULT 60;

ALTER TABLE grounds
    ADD CONSTRAINT chk_slot_duration
    CHECK (slot_duration_minutes > 0 AND slot_duration_minutes <= 480);

-- ── 2. Inventory reservations table ──────────────────────────
CREATE TABLE inventory_reservations (
    id                  UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id           UUID        NOT NULL REFERENCES tenants(id),
    ground_id           UUID        NOT NULL REFERENCES grounds(id),
    start_time          TIMESTAMPTZ NOT NULL,
    end_time            TIMESTAMPTZ NOT NULL,
    reservation_type    VARCHAR(30) NOT NULL,
    reservation_status  VARCHAR(30) NOT NULL DEFAULT 'HELD',
    expires_at          TIMESTAMPTZ,
    created_by          UUID        REFERENCES users(id),
    notes               TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_reservation_times CHECK (start_time < end_time)
);

-- ── 3. Performance indexes ────────────────────────────────────
CREATE INDEX idx_inv_res_ground_time
    ON inventory_reservations (ground_id, start_time, end_time);

CREATE INDEX idx_inv_res_ground_status
    ON inventory_reservations (ground_id, reservation_status);

CREATE INDEX idx_inv_res_tenant
    ON inventory_reservations (tenant_id);

CREATE INDEX idx_inv_res_expires_at
    ON inventory_reservations (expires_at)
    WHERE expires_at IS NOT NULL;

-- ── 4. GiST exclusion constraint (no overlapping blocking reservations) ──
-- Only HELD, PAYMENT_PENDING, CONFIRMED, MAINTENANCE block a slot.
-- CANCELLED and EXPIRED are non-blocking and are excluded from the constraint.
ALTER TABLE inventory_reservations
    ADD CONSTRAINT excl_no_overlapping_reservations
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    )
    WHERE (reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE'));

COMMENT ON TABLE inventory_reservations IS
    'Authoritative inventory table. Prevents double-bookings via GiST exclusion.';
COMMENT ON COLUMN inventory_reservations.reservation_type IS
    'BOOKING_HOLD | BOOKING_CONFIRMED | MAINTENANCE | ADMIN_CLOSURE';
COMMENT ON COLUMN inventory_reservations.reservation_status IS
    'Blocking: HELD | PAYMENT_PENDING | CONFIRMED | MAINTENANCE. Non-blocking: CANCELLED | EXPIRED';
