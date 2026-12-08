# GrydFynd — Payment Architecture (Milestone 9A)

> **Status:** M9A Foundation Implemented & Verified (Simulated / WireMock; Live Razorpay Sandbox BLOCKED — Credentials Required)  
> **Core Principle:** **Calendar is King** (`inventory_reservations` + PostgreSQL GiST `excl_no_overlapping_reservations` remain the single authoritative inventory concurrency mechanism).

---

## 1. Architectural Separation of Concerns

GrydFynd strictly separates inventory reservation state, payment attempt lifecycle, confirmed payment records, webhook inbox events, and late-payment compensation requirements:

| Concern | Authoritative Table | Responsibility |
|---|---|---|
| **Inventory & Concurrency** | `inventory_reservations` (`V4`, `V9`) | Blocking states (`HELD`, `PAYMENT_PENDING`, `CONFIRMED`, `MAINTENANCE`) protected by `excl_no_overlapping_reservations`; bounded `original_expires_at` and `payment_deadline_at`. |
| **Booking Metadata & Outcome** | `booking_details` (`V5`, `V8`, `V9`) | Authoritative `price_snapshot_paise`, `customer_id` / guest snapshot, non-blocking `payment_outcome` (`NONE`, `PAYMENT_PENDING`, `CAPTURED`, `CONFLICT_REFUND_REQUIRED`). |
| **Payment Attempts** | `payment_attempts` (`V9`) | Idempotent per `(booking_id, idempotency_key)`, integer paise, gateway order/payment correlation, `AMBIGUOUS` timeout recovery tracking. |
| **Captured Payments** | `payment_records` (`V8`, `V9`) | Preserves historical `STAFF_RECORDED` (`CASH`, `UPI_OFFLINE`), adds `GATEWAY_VERIFIED` (Razorpay) and isolated dev/test `SIMULATED_DEV` records with unique `(gateway_name, gateway_payment_id)` constraint. |
| **Webhook Inbox** | `webhook_events` (`V9`) | Signature-verified, PII-minimized inbox deduplicated by `(gateway_name, dedup_key)` and `(gateway_name, provider_event_id)` with exponential backoff retries (`max_retries = 5`). |
| **Compensation Queue** | `payment_compensations` (`V9`) | Durable M9B refund requirement created when a captured payment collides with `EXPIRED`, `CANCELLED`, or already-paid `CONFIRMED` bookings. |
| **Tenant Billing Config** | `tenant_billing_configs` (`V9`) | Foundation for commission bps, bounded extension caps, cancellation refund tiers, and non-tax receipts (`tax_enabled = false` by default). |

---

## 2. Two-Phase Order Creation (Zero DB Locks Over Network)

`PaymentOrderService` uses `TransactionTemplate` so no PostgreSQL row lock is held during external gateway HTTP calls:

1. **Tx 1 (`createPendingAttempt`):** Validates customer booking ownership, locks `inventory_reservations -> booking_details` (`PESSIMISTIC_WRITE`), checks `(booking_id, idempotency_key)` for replay, calculates payable paise server-side (`priceSnapshotPaise - sumRecordedAmountByBookingId`), transitions `HELD -> PAYMENT_PENDING` with bounded deadline, persists `PaymentAttempt(status = CREATED)`, and commits.
2. **External Call (No DB Tx):** Calls `PaymentGateway.createOrder(...)`.
3. **Tx 2:** Locks `payment_attempts` row and persists `gateway_order_id` (`ORDER_CREATED`), or `AMBIGUOUS` on timeout (`504` + scheduled recovery), or `FAILED` on deterministic rejection.

---

## 3. Canonical Lock Ordering & Shared Orchestration

Every state-changing confirmation, cancellation, offline payment, and recovery transaction acquires PostgreSQL row locks in identical order:

`inventory_reservations` (`FOR UPDATE`) -> `booking_details` (`FOR UPDATE`) -> `payment_attempts` (`FOR UPDATE`)

Both `PaymentVerificationService` (checkout callback) and `WebhookProcessingService` (async webhook inbox) route captured payments through `PaymentOrchestrationService.recordCapturedPayment(...)`. Confirmation publishes `BOOKING_CONFIRMED` `CalendarChangedEvent` via `@TransactionalEventListener(AFTER_COMMIT)`.

---

## 4. Bounded `PAYMENT_PENDING` Expiry & Late-Payment Policy

- **Bounded Deadline Policy:** Hold starts at `holdDurationMinutes = 10` (`original_expires_at`). Entering `PAYMENT_PENDING` extends the hold at most `maxPaymentPendingExtensionMinutes = 5`, capping total blocking duration at **15 minutes maximum**. Repeated payment attempts never push `payment_deadline_at` beyond `original_expires_at + 5m`.
- **Gateway-Safe Expiry:** `ReservationExpiryService` reads stale `PAYMENT_PENDING` candidates outside DB locks, checks `/orders/{id}/payments` outside DB locks, and releases expired/unresponsive holds (`EXPIRED`) while preserving unresolved `payment_attempts` for `PaymentRecoveryScheduler`.
- **Rejected Auto Re-Acquisition Policy:** Once a reservation is `EXPIRED` or `CANCELLED`, late captured payments **never** resurrect or re-acquire inventory — even if the interval remains unbooked. Instead, `PaymentOrchestrationService` persists the captured `PaymentRecord`, marks `booking_details.payment_outcome = CONFLICT_REFUND_REQUIRED`, and inserts a durable `payment_compensations` row for M9B refund execution.

---

## 5. Out of Scope in M9A (Deferred to M9B–M9D)

- Actual refund execution & Razorpay Refunds API (M9B) — **Complete (`V10` + WireMock/Simulated Verified)**
- Double-entry financial ledger (`ledger_transactions` / `ledger_entries`) (M9C)
- Platform commission collection & statutory GST invoices (M9C)
- Owner settlement batches & Razorpay Route payouts (M9C/M9D approval-gated)
- Financial reporting UI & CSV export (M9D)

> **Milestone 9B Update:** Refunds (`refunds`, `refund_request_groups`, `refund_audit_events`), cancellation policy snapshots (`cancellation_policies`, `booking_cancellation_policy_snapshots`), immutable downward corrections (`payment_corrections`), lease-backed reconciliation (`reconciliation_work`, `reconciliation_cases`), and M9A compensation fulfillment are now active. See [refund-architecture.md](refund-architecture.md).

> **Milestone 9C Update:** Every captured `GATEWAY_VERIFIED`/`SIMULATED_DEV` payment, `STAFF_RECORDED` offline collection, and late-capture compensation atomically enqueues a `financial_posting_events` row (`V11`) for double-entry ledger posting, `commission_snapshots` / `settlement_accruals` evaluation (`V12`), and sequential `PAYMENT_RECEIPT` PDF rendering (`V13`). See [financial-ledger.md](financial-ledger.md) and [accounting-posting-rules.md](accounting-posting-rules.md).
