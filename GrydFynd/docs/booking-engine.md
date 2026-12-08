# GrydFynd — Booking Engine & Concurrency Architecture (Phase 5)

## Core Principle: Calendar is King

All booking channels (customer self-service `CUSTOMER_APP` holds and staff-assisted `WALK_IN`, `PHONE`, `WHATSAPP`, `OWNER_CREATED`, `EXTERNAL` reservations) acquire inventory via the shared `ReservationAcquisitionService` backed by the single authoritative PostgreSQL table:
`inventory_reservations`.

There is no separate "holds" or "walk-in" table and no application-level in-memory lock. Concurrency correctness is enforced at the database layer via PostgreSQL's `EXCLUDE USING gist` constraint (`excl_no_overlapping_reservations`). Consistent lock ordering (`inventory_reservations` before `booking_details`) across confirmation, cancellation, and offline payment recording prevents race conditions and deadlocks.

See also [staff-pos.md](staff-pos.md) and [offline-payment-recording.md](offline-payment-recording.md).

---

## Reservation State Machine

```
                  ┌─────────────┐
                  │    HELD     │  (expires_at = now + 10 min, blocking)
                  └──────┬──────┘
           ┌─────────────┼─────────────┐
           ▼             ▼             ▼
    ┌───────────┐ ┌───────────┐ ┌───────────┐
    │ CONFIRMED │ │ CANCELLED │ │  EXPIRED  │
    └─────┬─────┘ └───────────┘ └───────────┘
          │        (non-blocking) (non-blocking)
          ▼
    ┌───────────┐
    │ CANCELLED │
    └───────────┘
    (non-blocking)
```

| Status | Blocking (`isBlocking()`) | Included in GiST Exclusion? |
|--------|---------------------------|-----------------------------|
| `HELD` | Yes | Yes |
| `PAYMENT_PENDING` | Yes | Yes |
| `CONFIRMED` | Yes | Yes |
| `MAINTENANCE` | Yes | Yes |
| `CANCELLED` | No | No |
| `EXPIRED` | No | No |

Allowed transitions:
- `HELD` → `CONFIRMED` (dev-only confirmation in Phase 5; payment gateway in Phase 9)
- `HELD` → `CANCELLED` (customer releases hold)
- `HELD` → `EXPIRED` (scheduler sweep or lazy expiry check)
- `CONFIRMED` → `CANCELLED` (customer cancels confirmed booking)

Terminal states (`CANCELLED`, `EXPIRED`) cannot transition to any other state. Once a reservation transitions to `CANCELLED` or `EXPIRED`, the GiST partial index predicate no longer matches it, immediately freeing the `[start_time, end_time)` slot for new bookings.

---

## Concurrency Control & Double-Booking Prevention

### 1. GiST Exclusion Constraint (Final Authority)
Defined in `V4__inventory_reservations_and_slot_config.sql`:
```sql
ALTER TABLE inventory_reservations
    ADD CONSTRAINT excl_no_overlapping_reservations
    EXCLUDE USING gist (
        ground_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    )
    WHERE (reservation_status IN ('HELD', 'PAYMENT_PENDING', 'CONFIRMED', 'MAINTENANCE'));
```
- **Half-open intervals `[)`**: Back-to-back slots `[10:00, 11:00)` and `[11:00, 12:00)` do not overlap (`&&` returns false) and both succeed.
- **Race condition behavior**: When $N$ concurrent requests attempt to hold the same slot, PostgreSQL's GiST index serializes the conflicting `INSERT`s. Exactly 1 commits; the remaining $N-1$ receive `DataIntegrityViolationException`, which `BookingHoldService` translates to `SlotUnavailableException` (HTTP `409 Conflict`).

### 2. Persistent Idempotency (`idempotency_records`)
`POST /api/v1/bookings/holds` requires an `Idempotency-Key` header:
- Unique constraint: `UNIQUE (user_id, operation, idempotency_key)`
- SHA-256 request fingerprint (`actorUserId | groundId | startTime | endTime`)
- Same key + same payload → replays original `BookingResponse` without creating a duplicate hold.
- Same key + different payload → throws `IdempotencyConflictException` (HTTP `422 Unprocessable Entity`).

### 3. Hold Expiry (Scheduled + Lazy)
- **Scheduled sweep**: `ReservationExpiryScheduler` runs every 15 seconds (`grydfynd.booking.expiry-check-interval-ms`), querying `idx_inv_res_held_expires` (`WHERE reservation_status = 'HELD' AND expires_at IS NOT NULL`) in batches of 50 (`grydfynd.booking.expiry-batch-size`).
- **Lazy expiry**: `BookingHoldService.createHold` and `BookingConfirmationService.confirmBooking` check `Instant.now().isAfter(expiresAt)` before acting, transitioning stale `HELD` rows to `EXPIRED` immediately so a user is never blocked by scheduler lag.

### 4. Audit Trail (`reservation_audit_events`)
Every state transition (`null → HELD`, `HELD → CONFIRMED`, `HELD → CANCELLED`, `CONFIRMED → CANCELLED`, `HELD → EXPIRED`) writes an immutable row to `reservation_audit_events` recording `previous_status`, `new_status`, `actor_type` (`USER`, `SYSTEM`, `SCHEDULER`), `reason`, and `correlation_id`.

---

## API Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| `POST` | `/api/v1/bookings/holds` | Required (`Idempotency-Key` header) | Create temporary slot hold (10m default) |
| `POST` | `/api/v1/bookings/{bookingId}/confirm` | Required (owner) | Confirm hold (dev-only flag `grydfynd.booking.dev-confirmation-enabled`) |
| `POST` | `/api/v1/bookings/{bookingId}/cancel` | Required (owner) | Cancel `HELD` or `CONFIRMED` booking |
| `GET` | `/api/v1/bookings/me?page=0&size=20` | Required | Paginated booking history for current user |
| `GET` | `/api/v1/bookings/{bookingId}` | Required (owner) | Full booking detail |

---

## Configuration (`application.yml`)

```yaml
grydfynd:
  booking:
    hold-duration-minutes: 10
    expiry-check-interval-ms: 15000
    expiry-batch-size: 50
    dev-confirmation-enabled: true # Set to false in production
    idempotency-ttl-hours: 24
```

---

## Paid-Booking Cancellation & Refund Integration (Milestone 9B)

- `BookingCancellationService` unlocks paid booking cancellation across customer (`/api/v1/bookings/{id}/cancel`), owner calendar (`/api/v1/tenants/{tenantId}/calendar/events/{resId}/cancel`), and Staff POS (`/api/v1/tenants/{tenantId}/pos/bookings/{id}/cancel`).
- All channels share `POST .../cancellation-preview` (`CancellationPolicyService` + `RefundEligibilityService`), transition `inventory_reservations` to `CANCELLED` (atomically freeing the GiST slot), cancel open payment attempts, persist `RefundRequestGroup` + per-payment `Refund` rows inside canonical DB locks (`inventory_reservations -> booking_details -> payment_records (id ASC)`), and dispatch gateway refunds **post-commit** outside DB transactions.
- Expired and already-cancelled slots never auto re-acquire on late payment captures; M9A compensations resolve deterministically through M9B 100% refunds without penalty deduction.
