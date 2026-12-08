# Owner Settlement Accruals & Batch Preparation (M9C)

## 1. Purpose & Bank-Transfer Isolation
`payout-execution-enabled` defaults to `false` across all profiles (`FinancialProperties.validate()` blocks enabling bank payouts without a dedicated payout module). M9C computes owner payable balances, tracks settlement accruals, and prepares/reviews/approves audited **settlement batches** stopping cleanly at `APPROVED`.

## 2. Eligibility & Exclusions
- Only online platform-collected payments (`GATEWAY_VERIFIED` or `SIMULATED_DEV` in dev/test fixtures) generate `settlement_accruals` rows.
- Offline cash/UPI (`STAFF_RECORDED`) and late/unallocated captures (`LATE_CAPTURE_UNALLOCATED`) **never** produce owner settlement accruals.
- `GATEWAY_VERIFIED` accruals begin in `PENDING_ELIGIBILITY` and require Finance/Platform confirmation (`POST /api/v1/admin/finance/settlement-accruals/{accrualId}/mark-eligible`); in `dev`/`test` profiles, confirmed `SIMULATED_DEV` bookings start `ELIGIBLE` to support automated QA without bank payouts.
- Cancelled or expired reservations mark accruals `HOLD_DISPUTE`, and processed refunds deduct from `net_accrual_paise` (transitioning zeroed accruals to `NOT_SETTLEABLE`).

## 3. Double-Allocation Protection & Batch Workflow
- Partial unique index `uq_active_settlement_accrual_item ON settlement_batch_items (settlement_accrual_id) WHERE active = TRUE` prevents an accrual from ever being included in two active batches concurrently.
- `SettlementBatchService.prepareBatch` locks eligible accruals `FOR UPDATE` inside a transaction (`DRAFT`).
- Strictly restricted to `FINANCE_MANAGER` or `PLATFORM_ADMIN` (`VENUE_OWNER` and `GROUND_STAFF` receive `403 Forbidden` when calling prepare/review/approve/cancel).
- `DRAFT -> UNDER_REVIEW -> APPROVED` (or `DRAFT/UNDER_REVIEW -> CANCELLED`, which sets batch items `active = FALSE` and restores accruals back to `ELIGIBLE`).
- `OwnerFinancialBalanceService` separates `platformCollectedGrossPaise`, `ownerHeldOfflineNetPaise`, `unallocatedCustomerFundsPaise`, `netCommissionPaise`, `ownerPayableBalancePaise`, and `ownerCommissionReceivableBalancePaise`.
