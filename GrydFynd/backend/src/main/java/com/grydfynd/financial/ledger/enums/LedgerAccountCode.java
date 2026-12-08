package com.grydfynd.financial.ledger.enums;

public enum LedgerAccountCode {
    GATEWAY_CLEARING("Gateway Clearing Account", AccountType.ASSET, NormalBalance.DEBIT, false),
    PLATFORM_BANK("Platform Bank Settlement Account", AccountType.ASSET, NormalBalance.DEBIT, false),
    OWNER_COMMISSION_RECEIVABLE("Owner Commission Receivable", AccountType.ASSET, NormalBalance.DEBIT, true),
    OWNER_PAYABLE("Owner Payable", AccountType.LIABILITY, NormalBalance.CREDIT, true),
    CUSTOMER_UNALLOCATED_FUNDS("Customer Unallocated Funds", AccountType.LIABILITY, NormalBalance.CREDIT, true),
    CUSTOMER_REFUND_PAYABLE("Customer Refund Payable", AccountType.LIABILITY, NormalBalance.CREDIT, true),
    PLATFORM_COMMISSION_REVENUE("Platform Commission Revenue", AccountType.REVENUE, NormalBalance.CREDIT, false),
    PLATFORM_SUBSCRIPTION_REVENUE("Platform Subscription Revenue (Reserved)", AccountType.REVENUE, NormalBalance.CREDIT, false),
    GATEWAY_PROCESSING_EXPENSE("Gateway Processing Expense", AccountType.EXPENSE, NormalBalance.DEBIT, false),
    FINANCIAL_ADJUSTMENT_EXPENSE("Approved Financial Adjustment Expense", AccountType.EXPENSE, NormalBalance.DEBIT, false);

    private final String defaultName;
    private final AccountType accountType;
    private final NormalBalance normalBalance;
    private final boolean tenantScoped;

    LedgerAccountCode(String defaultName, AccountType accountType, NormalBalance normalBalance, boolean tenantScoped) {
        this.defaultName = defaultName;
        this.accountType = accountType;
        this.normalBalance = normalBalance;
        this.tenantScoped = tenantScoped;
    }

    public String getDefaultName() { return defaultName; }
    public AccountType getAccountType() { return accountType; }
    public NormalBalance getNormalBalance() { return normalBalance; }
    public boolean isTenantScoped() { return tenantScoped; }
}
