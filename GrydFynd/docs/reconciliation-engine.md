# Payment & Refund Reconciliation Engine

## Lease-Based Worker Queue (`reconciliation_work`)
Workers claim due work items (`next_attempt_at <= clock_timestamp()`) atomically using PostgreSQL `FOR UPDATE SKIP LOCKED`:
- **Stale Lease Reclamation**: Any `PROCESSING` item whose `lease_expires_at` has elapsed (e.g., due to process crash) is automatically eligible for reclaim by another worker.
- **Fenced Completion**: Workers store a unique `claim_token` on claim and validate token ownership before finalizing or rescheduling, preventing stale workers from overwriting reclaimed progress.

## Supported Work Types (`ReconciliationWorkType`)
1. `PAYMENT_ATTEMPT_RECOVERY`: Reconciles `AMBIGUOUS` / unresolved orders via gateway `GET /orders/{id}/payments`.
2. `WEBHOOK_RETRY`: Re-executes failed webhook inbox records safely.
3. `REFUND_DISPATCH`: Dispatches newly queued gateway refunds.
4. `REFUND_RECONCILIATION`: Queries `GET /refunds/{id}` or `GET /payments/{id}/refunds` (matching `notes.refund_reference`) for `PROCESSING` or `RECONCILIATION_REQUIRED` refunds.
5. `COMPENSATION_EXECUTION`: Consumes M9A `payment_compensations` (`LATE_CAPTURE_AFTER_EXPIRY`, `LATE_CAPTURE_AFTER_CANCELLATION`, `DUPLICATE_CAPTURE`, `OVERPAYMENT_AFTER_CONFIRMED`) and executes full 100% refunds without deducting cancellation charges.

## Backoff, Permanent Failures & Escalation
- Transient errors retry with bounded exponential backoff (`30s * 2^attempt` + jitter, capped at `900s` = 15m, max `10` attempts).
- Non-retryable 4xx / invalid state errors (`GatewayRejectedException`) and retry exhaustion immediately transition work to `MANUAL_REVIEW` and open/update a `ReconciliationCase` for Finance/Admin inspection.
- Actuator `/actuator/info` and `GET /api/v1/admin/finance/reconciliation/metrics` expose live backlog metrics (pending/reconciliation-required/failed refunds, unresolved compensations, open cases, oldest unresolved case age).
