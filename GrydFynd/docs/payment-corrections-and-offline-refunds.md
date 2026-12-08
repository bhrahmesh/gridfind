# Payment Corrections & Offline Refunds

## Offline Refunds (`OfflineRefundService`)
- Applicable to `CASH` and `UPI_OFFLINE` payouts recorded by `VENUE_OWNER`, `VENUE_MANAGER`, `FINANCE_MANAGER`, or `PLATFORM_ADMIN` (`GROUND_STAFF` strictly blocked).
- Records `verification_type = STAFF_RECORDED`, explicit `processed_at` timestamp, and mandatory `external_transaction_ref` for `UPI_OFFLINE`.
- Supports both standalone partial/full offline refunds (`POST /api/v1/tenants/{tenantId}/refunds/offline`) and explicit disbursement confirmation for `REQUESTED` cancellation offline refunds (`POST /api/v1/tenants/{tenantId}/refunds/{refundId}/settle-offline`).
- Concurrency-safe against canonical row locks (`inventory_reservations -> booking_details -> payment_records (id ASC)`), refusing disbursements exceeding remaining refundable balance.

## Immutable Payment Corrections (`PaymentCorrectionService`)
- Append-only `payment_corrections` table records `ERRONEOUS_OVERSTATEMENT`, `VOID_FULL_ENTRY`, or `AMOUNT_ADJUSTMENT_DOWN` against mistaken `STAFF_RECORDED` payment entries.
- Strictly restricted to `VENUE_OWNER`, `FINANCE_MANAGER`, and `PLATFORM_ADMIN` (`GROUND_STAFF` and `VENUE_MANAGER` blocked with `403`).
- Gateway-backed payments (`GATEWAY_VERIFIED`, `SIMULATED_DEV`) are rejected with `400`; gateway captures must be reversed exclusively via gateway refunds.
- `PaymentRecordRepository.sumRecordedAmountByBookingId` natively subtracts `payment_corrections`, ensuring POS outstanding balances, checkout status, and refund capacity always stay 100% consistent.
