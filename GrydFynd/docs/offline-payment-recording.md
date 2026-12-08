# GrydFynd — Offline Payment Recording & Financial Integrity (Milestone 8)

> **Milestone:** M8 (Staff-Recorded Offline Cash & External UPI)  
> **Bridge to Milestone 9:** Stores immutable financial payment entries (`payment_records`) decoupled from reservation confirmation (`CONFIRMED` != `PAID`) without fabricating Razorpay/gateway verification IDs.

---

## 1. Schema & Compatibility (`V8__assisted_bookings_and_guest_customers.sql`)

```sql
payment_records (
    id                       UUID PRIMARY KEY,
    booking_id               UUID NOT NULL REFERENCES booking_details(id),
    tenant_id                UUID NOT NULL REFERENCES tenants(id),
    amount_paise             INTEGER NOT NULL CHECK (amount_paise > 0),
    currency                 VARCHAR(3) NOT NULL DEFAULT 'INR',
    payment_method           VARCHAR(30) NOT NULL, -- CASH | UPI_OFFLINE
    verification_type        VARCHAR(30) NOT NULL DEFAULT 'STAFF_RECORDED',
    payment_record_status    VARCHAR(30) NOT NULL DEFAULT 'RECORDED',
    external_transaction_ref VARCHAR(100),
    notes                    TEXT,
    recorded_by_user_id      UUID NOT NULL REFERENCES users(id),
    received_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    idempotency_key          VARCHAR(100),
    correlation_id           VARCHAR(100),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now()
)
```

- **Integer Paise:** Zero floating-point money types (`amount_paise > 0`).
- **Verification Separation:** Every M8 entry stores `verification_type = 'STAFF_RECORDED'`. `GATEWAY_VERIFIED` and `payment_orders` / `webhook_events` settlement tracking remain reserved for Milestone 9 (Razorpay).

---

## 2. Derived Payment Status & Partial Balances

Reservation status (`HELD`, `CONFIRMED`, `CANCELLED`, `EXPIRED`) and payment status (`UNPAID`, `PARTIALLY_PAID`, `PAID`) remain independent:
- **`UNPAID`**: `collectedPaise == 0`
- **`PARTIALLY_PAID`**: `0 < collectedPaise < priceSnapshotPaise`
- **`PAID`**: `collectedPaise >= priceSnapshotPaise`
- `outstandingPaise = max(0, priceSnapshotPaise - collectedPaise)`
- Submitting a booking with `Pay Later` inserts no fabricated zero-value payment record.

---

## 3. Payment Recording API & Persistent Idempotency

- **Initial Payment:** Optional `initialPayment` inside `POST /api/v1/tenants/{tenantId}/pos/bookings` commits atomically within the booking creation transaction. If GiST slot acquisition fails (`409`), the entire transaction rolls back — zero orphan payment records are ever created.
- **Subsequent Balance Collection:** `POST /api/v1/tenants/{tenantId}/pos/bookings/{bookingId}/payments` (requires `Idempotency-Key` header):
  - Same key + same fingerprint -> idempotent replay returning current `AssistedBookingResponse` with no duplicate `payment_records` row and no duplicate `PAYMENT_RECORDED` event.
  - Same key + different amount/method/ref -> HTTP `422 Unprocessable Entity` (`IdempotencyConflictException`).

---

## 4. Concurrency Control & Strict Lock Ordering

To prevent concurrent requests from collecting more than `outstandingPaise` AND prevent lock-order deadlocks with cancellation/confirmation:
1. Acquire `PESSIMISTIC_WRITE` lock on `inventory_reservations` (`findByIdForUpdate`) **first**.
2. Acquire `PESSIMISTIC_WRITE` lock on `booking_details` (`findByIdForUpdate`) **second**.
3. Verify `reservation_status == CONFIRMED`.
4. Sum `RECORDED` entries in `payment_records` and enforce `amountPaise <= (priceSnapshotPaise - collectedPaise)`.
5. Insert immutable `PaymentRecord`, save `ReservationAuditEvent`, persist `IdempotencyRecord`, and publish `CalendarChangedEvent` (`PAYMENT_RECORDED`) `AFTER_COMMIT`.

---

## 5. Immutability, Cancellation Policy & Limitations (Deferred to M9)

- **No Silent Reversals or Deletions:** `payment_records` rows cannot be updated or deleted from POS endpoints.
- **Paid-Booking Cancellation Guard:** Until Milestone 9 implements formal refunds and credit notes, `BookingCancellationService` rejects cancelling any booking that has `collectedPaise > 0` (`409 Conflict`, preserving financial integrity), whereas unpaid `HELD`/`CONFIRMED` reservations (`collectedPaise == 0`) cancel cleanly and release their GiST slot immediately.
- **Daily Operational Summary:** `GET /api/v1/tenants/{tenantId}/pos/summary` explicitly separates *bookings created on the selected day*, *reservations scheduled for the selected day*, and *staff-recorded payments received on the selected day*, hiding financial metrics when `financialsVisible == false` (`GROUND_STAFF`).
