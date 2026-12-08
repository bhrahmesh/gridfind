# GrydFynd — Payment & Reservation State Machines (M9A)

## 1. Payment Attempt State Machine (`payment_attempts.status`)

```text
CREATED ──(gateway order created)──► ORDER_CREATED ──► PENDING / AUTHORIZED ──► CAPTURED (terminal)
   │                                       │                    │
   ├──(HTTP read timeout)───────────► AMBIGUOUS                 ├──► FAILED (retryable via new attempt)
   ├──(4xx / 5xx gateway error)─────► FAILED                    └──► EXPIRED / CANCELLED (terminal)
   └──(booking expired / cancelled)─► EXPIRED / CANCELLED
```

- **Out-of-Order Protection:** Once `payment_attempts.status` reaches terminal `CAPTURED` (or `payment_records` contains `(gateway_name, gateway_payment_id)`), late or out-of-order `payment.authorized` / `payment.failed` events are ignored idempotently without regressing state.

---

## 2. Reservation vs. Booking Payment Outcome State Interaction

`inventory_reservations.reservation_status` protects time-interval exclusivity via PostgreSQL GiST `excl_no_overlapping_reservations`.  
`booking_details.payment_outcome` reports financial/compensation outcomes cleanly without introducing blocking states after expiry:

| Reservation Status | Booking Payment Outcome | Trigger | Inventory Blocked? | Compensation Created? |
|---|---|---|---|---|
| `HELD` | `NONE` | Hold acquired (`V5`) | Yes (`expires_at`) | No |
| `PAYMENT_PENDING` | `PAYMENT_PENDING` | Payment order created (`V9`) | Yes (capped at `original + 5m`) | No |
| `CONFIRMED` | `CAPTURED` | Verified captured payment within deadline | Yes (permanent) | No |
| `CONFIRMED` | `CONFLICT_REFUND_REQUIRED` | Duplicate gateway capture OR overpayment vs concurrent M8 offline payment | Yes (for #1 booking) | Yes (`DUPLICATE_CAPTURE` / `OVERPAYMENT_AFTER_CONFIRMED`) |
| `EXPIRED` | `NONE` | Hold / bounded deadline elapsed without capture | No | No |
| `EXPIRED` | `CONFLICT_REFUND_REQUIRED` | Captured payment arrives after expiry (whether slot reallocated or still free) | **No** (stays `EXPIRED`) | Yes (`LATE_CAPTURE_AFTER_EXPIRY`) |
| `CANCELLED` | `CONFLICT_REFUND_REQUIRED` | Captured payment arrives after cancellation | **No** (stays `CANCELLED`) | Yes (`LATE_CAPTURE_AFTER_CANCELLATION`) |

---

## 3. Webhook Inbox State Machine (`webhook_events.status`)

`RECEIVED -> PROCESSING -> PROCESSED | IGNORED`  
`PROCESSING -> (transient error & retry_count < max_retries) -> FAILED -> (scheduled backoff retry) -> PROCESSED | DEAD_LETTER`

---

## 4. Refund & Compensation Resolution Flow (M9B)

- `payment_compensations.status`: `REQUIRED -> IN_PROGRESS -> COMPLETED | MANUAL_REVIEW`.
- Completing an M9A compensation creates a 100% full-amount `Refund` without deducting cancellation charges and marks `payment_compensations.status = COMPLETED` (`resolved_at = now()`) **only** when the linked `Refund` reaches `PROCESSED`.
- See [refund-state-machine.md](refund-state-machine.md) for the complete `RefundStatus` machine (`REQUESTED -> PROCESSING | PROCESSED | FAILED | RECONCILIATION_REQUIRED`).
