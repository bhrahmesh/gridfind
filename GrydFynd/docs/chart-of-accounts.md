# Controlled Chart of Accounts (`PLATFORM_INR`)

Platform control accounts have `tenant_id = NULL` (`control_account = TRUE`). Tenant liability/receivable accounts are created lazily and deterministically per tenant within `PLATFORM_INR`.

| Account Code | Type | Normal Balance | Scope | Usage |
| :--- | :--- | :--- | :--- | :--- |
| `GATEWAY_CLEARING` | ASSET | DEBIT | Platform Control | Gross funds captured through Razorpay (`GATEWAY_VERIFIED`) or `SIMULATED_DEV` awaiting settlement/refund |
| `PLATFORM_BANK` | ASSET | DEBIT | Platform Control | Future bank-settled cash / reserve clearing control account |
| `CUSTOMER_UNALLOCATED_FUNDS` | LIABILITY | CREDIT | Tenant Scoped | Late-capture or over-expiry customer funds (`LATE_CAPTURE_UNALLOCATED`) held strictly outside `OWNER_PAYABLE` until refunded |
| `OWNER_PAYABLE` | LIABILITY | CREDIT | Tenant Scoped | Net platform-held funds owed to venue owner after gateway capture and commission deduction |
| `OWNER_COMMISSION_RECEIVABLE` | ASSET | DEBIT | Tenant Scoped | Platform commission receivable owed by venue owner when an offline commission policy applies (`ALL_SOURCES` / `OFFLINE_ONLY`) |
| `PLATFORM_COMMISSION_REVENUE` | REVENUE | CREDIT | Platform Control | Platform commission revenue recognized (and debited on refund/correction commission reversal) |
| `PLATFORM_SUBSCRIPTION_REVENUE` | REVENUE | CREDIT | Platform Control | Reserved for future SaaS subscription fee postings |
| `GATEWAY_PROCESSING_EXPENSE` | EXPENSE | DEBIT | Platform Control | Reserved for verified gateway MDR / settlement fee postings |
| `FINANCIAL_ADJUSTMENT_EXPENSE` | EXPENSE | DEBIT | Platform Control | Controlled write-off / rounding adjustment expense account |
