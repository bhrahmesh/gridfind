# Historical Financial Data Backfill Guide (M9C)

## 1. Safe & Idempotent Design (`HistoricalBackfillService`)
When upgrading an existing database (`V1`–`V10` operational history) to `V11`–`V13`:
- Pre-M9C `payment_records`, `refunds`, and `payment_corrections` do not initially have `financial_posting_events` or `ledger_transactions`.
- Never execute blind SQL backfills or fabricate unverified historical commission agreements, GST rates, gateway MDR fees, or bank payouts.

## 2. Running Dry-Run vs Execution
- **Dry Run (`POST /api/v1/admin/finance/backfill?dryRun=true`, PLATFORM_ADMIN / global FINANCE_MANAGER):**
  Inventories all `RECORDED` payments (grouped into online, late/unallocated, and offline), `PROCESSED` refunds, and `payment_corrections` without writing any ledger rows or commission snapshots.
- **Execution (`POST /api/v1/admin/finance/backfill?dryRun=false`):**
  1. Processes payments with `historicalBackfill = true`:
     - `GATEWAY_VERIFIED` / `SIMULATED_DEV` pre-existing payments receive `CommissionSnapshotStatus.UNCLASSIFIED` with `0` commission (no fabricated fees) and post `PAYMENT_CAPTURE` (`DEBIT GATEWAY_CLEARING`, `CREDIT OWNER_PAYABLE`).
     - Late captures post `LATE_CAPTURE_UNALLOCATED` (`CUSTOMER_UNALLOCATED_FUNDS`).
     - Offline `STAFF_RECORDED` cash/UPI payments post `NOOP` events.
  2. Processes `PROCESSED` refunds and `payment_corrections` cleanly using original source classification.
  3. Verifies idempotency: re-running `backfill` skips any event already `POSTED` or `NOOP` (`newlyPostedTransactions == 0`) and asserts `trialBalanceBalancedAfterRun == true`.
