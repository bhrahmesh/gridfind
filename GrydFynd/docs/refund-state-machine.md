# Refund State Machine & Transitions

## States (`RefundStatus`)
- `REQUESTED`: Refund obligation created and capacity reserved against `payment_record.valid_collected - reserved_refunds`. Offline `STAFF_RECORDED` cancellation refunds stay `REQUESTED` until staff confirms payout.
- `PROCESSING`: Claimed for gateway dispatch (`gatewayRefundId` attached if returned `pending` synchronously).
- `RECONCILIATION_REQUIRED`: Gateway dispatch timed out or encountered ambiguous transport failure. Duplicate `POST /refund` is forbidden until `GET /refunds/{id}` or `GET /payments/{id}/refunds` reconciles by `notes.refund_reference`.
- `PROCESSED` *(Terminal)*: Confirmed by synchronous gateway response, gateway reconciliation query, signed Razorpay webhook (`refund.processed`), or authorized offline settlement (`CASH`/`UPI_OFFLINE` with timestamp & ref). Triggers automatic resolution (`COMPLETED`) of any linked `payment_compensations` record.
- `FAILED` *(Terminal)*: Rejected or failed at gateway. Preserves `failure_code` and `failure_reason`. Explicit operator retry creates a **new** linked `refunds` row with a fresh `refund_reference` and `idempotency_key` while keeping original failure evidence intact.

## Legal Transitions
- `REQUESTED -> PROCESSING | PROCESSED | FAILED | RECONCILIATION_REQUIRED`
- `PROCESSING -> PROCESSED | FAILED | RECONCILIATION_REQUIRED`
- `RECONCILIATION_REQUIRED -> PROCESSING | PROCESSED | FAILED`
- `PROCESSED` / `FAILED` -> terminal (immune to out-of-order `refund.created` webhooks)
