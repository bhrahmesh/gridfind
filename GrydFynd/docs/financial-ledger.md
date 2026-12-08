# Financial Ledger Architecture (Milestone 9C)

## 1. Core Principles
- **Calendar is King** remains inviolate: `inventory_reservations` and `excl_no_overlapping_reservations` remain the sole authoritative reservation system.
- **Every financial event must be traceable, idempotent, balanced, and auditable.**
- Ledger postings consume committed M9A/M9B operational events (`payment_records`, `refunds`, `payment_corrections`, `payment_compensations`) via a durable transactional outbox (`financial_posting_events`) and never roll back or mutate inventory.

## 2. Database Schema (`V11__financial_ledger.sql`)
- `accounting_books`: Explicit book & currency boundary. Default seeded book: `PLATFORM_INR` (`book_type = 'PLATFORM'`, `currency = 'INR'`).
- `ledger_accounts`: Controlled Chart of Accounts rows scoped to `(accounting_book_id, COALESCE(tenant_id, nil), account_code, currency)` (`uq_ledger_account_identity`). Arbitrary client account creation is prohibited.
- `ledger_transactions`: Immutable balanced transaction headers with idempotency key `(accounting_book_id, source_event_type, source_event_id, posting_purpose)` (`uq_ledger_tx_source_purpose`), booking/payment/refund FKs, `reversal_of_transaction_id`, `effective_at`, and `posted_at`.
- `ledger_entries`: Individual integer-paise (`BIGINT CHECK (amount_paise > 0)`) `DEBIT` and `CREDIT` lines linked to `ledger_transactions` and `ledger_accounts`.
- `financial_posting_events`: Durable outbox queue with lease ownership (`lease_owner`, `claim_token`, `lease_expires_at`), attempt counter, exponential retry schedule (`next_attempt_at`), and strict `(event_type, source_id, posting_purpose)` uniqueness.
- `financial_audit_events`: Append-only financial audit trail capturing `LEDGER_TRANSACTION_POSTED`, `COMMISSION_RECOGNIZED`, `COMMISSION_REVERSED`, `SETTLEMENT_BATCH_PREPARED`, `SETTLEMENT_BATCH_APPROVED`, `FINANCIAL_DOCUMENT_ISSUED`, and backfill/worker failures.

## 3. PostgreSQL Trigger Invariants
- `fn_validate_ledger_entry_insert`: Rejects inserts into non-`DRAFT` transactions, currency mismatches against the transaction/account, accounting-book mismatches, and cross-tenant account usage inside tenant transactions.
- `fn_check_ledger_transaction_balanced` (`DEFERRABLE INITIALLY DEFERRED` constraint trigger `trg_ledger_tx_balanced`): Enforces on `COMMIT` that every `POSTED` transaction has `COUNT(entries) >= 2`, at least one `DEBIT` and one `CREDIT`, and `SUM(DEBIT) == SUM(CREDIT)`.
- `fn_prevent_posted_entry_mutation` / `fn_prevent_posted_tx_mutation`: Prohibits `UPDATE` or `DELETE` on posted `ledger_entries` and `ledger_transactions`. Corrections must be posted as reversing/compensating transactions.
- `fn_protect_used_ledger_account`: Blocks deleting any `ledger_account` referenced by `ledger_entries`.
