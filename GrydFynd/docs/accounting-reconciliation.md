# Accounting Reconciliation & Trial Balance Verification (M9C)

## 1. Real-Time Trial Balance (`TrialBalanceService`)
- `GET /api/v1/admin/finance/ledger/trial-balance` aggregates `openingDebitPaise`, `openingCreditPaise`, `periodDebitPaise`, `periodCreditPaise`, closing debits/credits, and normal-balance signed net balances from `POSTED` transactions.
- When scoped by `tenantId`, `LedgerEntryRepository.computeTrialBalanceAggregates` includes both the tenant's own `ledger_accounts` and the platform control account legs of transactions where `lt.tenant_id = :tenantId`, ensuring every per-tenant trial balance is self-balancing (`closingDifferencePaise == 0`).

## 2. Continuous Integrity Checks (`AccountingReconciliationService`)
`GET /api/v1/admin/finance/accounting-reconciliation` verifies:
1. Trial balance balanced (`closingDifferencePaise == 0`)
2. Zero unbalanced `POSTED` transactions in `ledger_transactions`
3. Zero `FAILED` / `MANUAL_REVIEW` events in `financial_posting_events`
4. Zero `RECORDED` payments missing `POSTED`/`NOOP` ledger posting coverage
5. Zero `PROCESSED` refunds missing `POSTED`/`NOOP` ledger posting coverage
6. Zero `FAILED` / `MANUAL_REVIEW` jobs in `financial_document_jobs`
7. Zero commission discrepancies (`reversed > recognized` or recognized while `ESTIMATED`)
8. Zero orphaned `IN_BATCH` settlement accruals without an active `settlement_batch_items` row

`FinancialMetricsService` publishes ledger queue depths and failure counters onto Spring Boot Actuator `/actuator/info` (`financialLedger`).
