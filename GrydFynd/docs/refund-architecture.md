# Refund Architecture (Milestone 9B)

## Design Principles
1. **Calendar is King**: `inventory_reservations` and PostgreSQL `excl_no_overlapping_reservations` remain the sole authority for slot occupancy and availability.
2. **Strict Concept Separation**: Reservation lifecycle (`CONFIRMED`, `CANCELLED`, `EXPIRED`), payment attempts, payment records (`STAFF_RECORDED`, `GATEWAY_VERIFIED`, `SIMULATED_DEV`), refund records, compensation requirements, and reconciliation cases remain decoupled state machines.
3. **No Auto Re-acquisition**: Expired or cancelled reservations never resurrect slots on late captures; excess/late funds flow deterministically through `payment_compensations` -> full 100% `refunds`.
4. **Canonical Global Lock Order**:
   `inventory_reservations (FOR UPDATE)` -> `booking_details (FOR UPDATE)` -> `payment_attempts (id ASC)` -> `payment_records (id ASC)` -> `refunds / refund_request_groups` -> `payment_compensations` -> `reconciliation_work / reconciliation_cases`.
5. **Non-blocking Gateway Network Execution**: Gateway HTTP calls (`POST /payments/{id}/refund`, `GET /refunds/{id}`, `GET /payments/{id}/refunds`) execute strictly **outside** database transactions via short Claim TX -> Gateway Call -> Finalize TX phases.

## Core Data Model (`V10`)
- `cancellation_policies`: Per-tenant configurable refund schedules, calculation basis, and allocation strategy.
- `booking_cancellation_policy_snapshots`: Immutable snapshot captured at reservation/hold acquisition so future policy edits never retroactively alter existing customers.
- `payment_corrections`: Append-only downward corrections on erroneous `STAFF_RECORDED` entries.
- `refund_request_groups`: Cancellation or multi-payment refund summary header storing applied bps, valid collected total, refund total, and retained charge.
- `refunds`: Payment-record-linked refund execution rows with unique constraints on `(gateway_provider, gateway_refund_id)`, `(payment_record_id, idempotency_key)`, and active `compensation_id` (`WHERE compensation_id IS NOT NULL AND refund_status <> 'FAILED'`).
- `refund_audit_events`: Immutable transition audit log for every refund state transition.
- `reconciliation_work` & `reconciliation_cases`: Lease-backed worker queue (`FOR UPDATE SKIP LOCKED`) and manual finance exception case management.

> **Milestone 9C Accounting Integration:** Processed refunds (`RefundStateService`) and immutable payment corrections (`PaymentCorrectionService`) atomically enqueue durable `financial_posting_events` to post `REFUND_SETTLEMENT`, `COMPENSATION_REFUND`, proportional `COMMISSION_REVERSAL`, and `PAYMENT_CORRECTION_ADJUSTMENT` ledger transactions, deduct from eligible `settlement_accruals`, and generate sequential `REFUND_RECEIPT` PDFs cleanly after terminal `PROCESSED` state. See [financial-ledger.md](financial-ledger.md) and [accounting-posting-rules.md](accounting-posting-rules.md).
