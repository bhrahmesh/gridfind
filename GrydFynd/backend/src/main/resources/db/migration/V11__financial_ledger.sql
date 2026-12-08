-- ============================================================
-- V11: Double-Entry Financial Ledger & Durable Posting (M9C)
-- ============================================================
-- Introduces controlled accounting books, chart of accounts,
-- immutable double-entry ledger transactions & entries,
-- database-enforced balancing & immutability triggers, durable
-- financial posting queue, and financial audit trail.
-- ============================================================

-- ── 1. Accounting Books (Strict Legal / Book Boundary) ────────
CREATE TABLE accounting_books (
    id         UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    book_code  VARCHAR(60) NOT NULL UNIQUE,
    book_name  VARCHAR(150) NOT NULL,
    book_type  VARCHAR(30) NOT NULL CHECK (book_type IN ('PLATFORM', 'OWNER')),
    tenant_id  UUID        REFERENCES tenants(id),
    currency   VARCHAR(3)  NOT NULL DEFAULT 'INR',
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_accounting_book_scope CHECK (
        (book_type = 'PLATFORM' AND tenant_id IS NULL)
        OR (book_type = 'OWNER' AND tenant_id IS NOT NULL)
    )
);

-- Seed default Platform Marketplace Book (INR)
INSERT INTO accounting_books (book_code, book_name, book_type, tenant_id, currency, active)
VALUES ('PLATFORM_INR', 'GrydFynd Platform Marketplace Book (INR)', 'PLATFORM', NULL, 'INR', TRUE);

-- ── 2. Controlled Chart of Accounts ───────────────────────────
CREATE TABLE ledger_accounts (
    id                 UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    accounting_book_id UUID         NOT NULL REFERENCES accounting_books(id),
    tenant_id          UUID         REFERENCES tenants(id),
    account_code       VARCHAR(60)  NOT NULL,
    account_name       VARCHAR(150) NOT NULL,
    account_type       VARCHAR(20)  NOT NULL CHECK (account_type IN ('ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'EXPENSE')),
    normal_balance     VARCHAR(10)  NOT NULL CHECK (normal_balance IN ('DEBIT', 'CREDIT')),
    currency           VARCHAR(3)   NOT NULL DEFAULT 'INR',
    is_control_account BOOLEAN      NOT NULL DEFAULT FALSE,
    active             BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_ledger_account_scope
    ON ledger_accounts (
        accounting_book_id,
        COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
        account_code,
        currency
    );

CREATE INDEX idx_ledger_accounts_book_tenant
    ON ledger_accounts (accounting_book_id, tenant_id, active);

-- Seed Platform Marketplace Control Accounts in PLATFORM_INR book
INSERT INTO ledger_accounts (accounting_book_id, tenant_id, account_code, account_name, account_type, normal_balance, currency, is_control_account, active)
SELECT ab.id, NULL, v.code, v.name, v.atype, v.nbal, 'INR', TRUE, TRUE
FROM accounting_books ab
CROSS JOIN (VALUES
    ('GATEWAY_CLEARING',              'Gateway Clearing Account (Razorpay/Simulated)', 'ASSET',   'DEBIT'),
    ('PLATFORM_BANK',                 'Platform Bank Settlement Account',              'ASSET',   'DEBIT'),
    ('PLATFORM_COMMISSION_REVENUE',   'Platform Commission Revenue',                   'REVENUE', 'CREDIT'),
    ('PLATFORM_SUBSCRIPTION_REVENUE', 'Platform Subscription Revenue (Reserved)',      'REVENUE', 'CREDIT'),
    ('GATEWAY_PROCESSING_EXPENSE',    'Gateway Processing Expense',                    'EXPENSE', 'DEBIT'),
    ('FINANCIAL_ADJUSTMENT_EXPENSE',  'Approved Financial Adjustment Expense',         'EXPENSE', 'DEBIT')
) AS v(code, name, atype, nbal)
WHERE ab.book_code = 'PLATFORM_INR';

-- ── 3. Immutable Double-Entry Ledger Transactions ─────────────
CREATE TABLE ledger_transactions (
    id                         UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    accounting_book_id         UUID         NOT NULL REFERENCES accounting_books(id),
    tenant_id                  UUID         REFERENCES tenants(id),
    status                     VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'POSTED')),
    transaction_type           VARCHAR(50)  NOT NULL,
    source_event_type          VARCHAR(60)  NOT NULL,
    source_event_id            UUID         NOT NULL,
    posting_purpose            VARCHAR(60)  NOT NULL DEFAULT 'PRIMARY',
    posting_rule_version       INTEGER      NOT NULL DEFAULT 1,
    booking_id                 UUID         REFERENCES booking_details(id),
    payment_record_id          UUID         REFERENCES payment_records(id),
    refund_id                  UUID         REFERENCES refunds(id),
    payment_correction_id      UUID         REFERENCES payment_corrections(id),
    currency                   VARCHAR(3)   NOT NULL DEFAULT 'INR',
    description                TEXT         NOT NULL,
    reversal_of_transaction_id UUID         REFERENCES ledger_transactions(id),
    effective_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    posted_at                  TIMESTAMPTZ,
    created_by_user_id         UUID         REFERENCES users(id),
    correlation_id             VARCHAR(100),
    created_at                 TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_ledger_tx_posted_ts CHECK (
        (status = 'DRAFT' AND posted_at IS NULL)
        OR (status = 'POSTED' AND posted_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uq_ledger_tx_source_purpose
    ON ledger_transactions (accounting_book_id, source_event_type, source_event_id, posting_purpose);

CREATE INDEX idx_ledger_tx_book_tenant_effective
    ON ledger_transactions (accounting_book_id, tenant_id, effective_at DESC);

CREATE INDEX idx_ledger_tx_booking
    ON ledger_transactions (booking_id) WHERE booking_id IS NOT NULL;

CREATE INDEX idx_ledger_tx_payment
    ON ledger_transactions (payment_record_id) WHERE payment_record_id IS NOT NULL;

CREATE INDEX idx_ledger_tx_refund
    ON ledger_transactions (refund_id) WHERE refund_id IS NOT NULL;

CREATE UNIQUE INDEX uq_ledger_tx_reversal
    ON ledger_transactions (reversal_of_transaction_id) WHERE reversal_of_transaction_id IS NOT NULL;

-- ── 4. Immutable Double-Entry Ledger Entries ──────────────────
CREATE TABLE ledger_entries (
    id                    UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    ledger_transaction_id UUID        NOT NULL REFERENCES ledger_transactions(id),
    ledger_account_id     UUID        NOT NULL REFERENCES ledger_accounts(id),
    entry_direction       VARCHAR(10) NOT NULL CHECK (entry_direction IN ('DEBIT', 'CREDIT')),
    amount_paise          BIGINT      NOT NULL CHECK (amount_paise > 0),
    currency              VARCHAR(3)  NOT NULL DEFAULT 'INR',
    description           TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_ledger_entries_tx
    ON ledger_entries (ledger_transaction_id);

CREATE INDEX idx_ledger_entries_account_dir
    ON ledger_entries (ledger_account_id, entry_direction, currency);

-- ── 5. Database-Enforced Accounting & Immutability Triggers ───
CREATE OR REPLACE FUNCTION fn_validate_ledger_entry_insert()
RETURNS TRIGGER AS $$
DECLARE
    v_tx   RECORD;
    v_acct RECORD;
BEGIN
    SELECT id, accounting_book_id, tenant_id, status, currency
      INTO v_tx
      FROM ledger_transactions
     WHERE id = NEW.ledger_transaction_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Ledger transaction % does not exist', NEW.ledger_transaction_id;
    END IF;

    IF v_tx.status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Cannot insert entries into finalized ledger transaction % (status=%)',
            v_tx.id, v_tx.status;
    END IF;

    SELECT id, accounting_book_id, tenant_id, currency, active
      INTO v_acct
      FROM ledger_accounts
     WHERE id = NEW.ledger_account_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Ledger account % does not exist', NEW.ledger_account_id;
    END IF;

    IF v_acct.active IS NOT TRUE THEN
        RAISE EXCEPTION 'Cannot post entry to inactive ledger account %', v_acct.id;
    END IF;

    IF v_acct.accounting_book_id <> v_tx.accounting_book_id THEN
        RAISE EXCEPTION 'Account % belongs to accounting book %, expected %',
            v_acct.id, v_acct.accounting_book_id, v_tx.accounting_book_id;
    END IF;

    IF v_acct.tenant_id IS NOT NULL AND (v_tx.tenant_id IS NULL OR v_acct.tenant_id <> v_tx.tenant_id) THEN
        RAISE EXCEPTION 'Account % belongs to tenant %, incompatible with transaction tenant %',
            v_acct.id, v_acct.tenant_id, v_tx.tenant_id;
    END IF;

    IF NEW.currency <> v_tx.currency OR v_acct.currency <> v_tx.currency THEN
        RAISE EXCEPTION 'Currency mismatch: entry=%, account=%, transaction=%',
            NEW.currency, v_acct.currency, v_tx.currency;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_entries_validate_insert
    BEFORE INSERT ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION fn_validate_ledger_entry_insert();

CREATE OR REPLACE FUNCTION fn_prevent_posted_entry_mutation()
RETURNS TRIGGER AS $$
DECLARE
    v_status VARCHAR(20);
BEGIN
    SELECT status INTO v_status FROM ledger_transactions WHERE id = OLD.ledger_transaction_id;
    IF v_status = 'POSTED' THEN
        RAISE EXCEPTION 'Posted ledger entry % cannot be modified or deleted', OLD.id;
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_posted_entry_mutation();

CREATE OR REPLACE FUNCTION fn_prevent_posted_tx_mutation()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status = 'POSTED' THEN
            RAISE EXCEPTION 'Posted ledger transaction % cannot be deleted', OLD.id;
        END IF;
        RETURN OLD;
    END IF;

    IF OLD.status = 'POSTED' THEN
        RAISE EXCEPTION 'Posted ledger transaction % is immutable', OLD.id;
    END IF;

    IF NEW.status = 'POSTED' AND NEW.posted_at IS NULL THEN
        NEW.posted_at := now();
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_tx_immutable
    BEFORE UPDATE OR DELETE ON ledger_transactions
    FOR EACH ROW EXECUTE FUNCTION fn_prevent_posted_tx_mutation();

CREATE OR REPLACE FUNCTION fn_assert_posted_tx_balanced()
RETURNS TRIGGER AS $$
DECLARE
    v_count  INTEGER;
    v_debit  BIGINT;
    v_credit BIGINT;
BEGIN
    IF NEW.status <> 'POSTED' THEN
        RETURN NEW;
    END IF;

    SELECT COUNT(*),
           COALESCE(SUM(CASE WHEN entry_direction = 'DEBIT'  THEN amount_paise ELSE 0 END), 0),
           COALESCE(SUM(CASE WHEN entry_direction = 'CREDIT' THEN amount_paise ELSE 0 END), 0)
      INTO v_count, v_debit, v_credit
      FROM ledger_entries
     WHERE ledger_transaction_id = NEW.id;

    IF v_count < 2 THEN
        RAISE EXCEPTION 'Posted ledger transaction % must have at least 2 entries (found %)', NEW.id, v_count;
    END IF;

    IF v_debit <= 0 OR v_credit <= 0 THEN
        RAISE EXCEPTION 'Posted ledger transaction % must have both positive DEBIT (%) and CREDIT (%) totals',
            NEW.id, v_debit, v_credit;
    END IF;

    IF v_debit <> v_credit THEN
        RAISE EXCEPTION 'Ledger transaction % is unbalanced: debit=% credit=%', NEW.id, v_debit, v_credit;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_ledger_tx_balanced
    AFTER INSERT OR UPDATE ON ledger_transactions
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_assert_posted_tx_balanced();

CREATE OR REPLACE FUNCTION fn_protect_used_ledger_account()
RETURNS TRIGGER AS $$
DECLARE
    v_has_history BOOLEAN;
BEGIN
    SELECT EXISTS (SELECT 1 FROM ledger_entries WHERE ledger_account_id = OLD.id) INTO v_has_history;
    IF v_has_history THEN
        IF TG_OP = 'DELETE' THEN
            RAISE EXCEPTION 'Cannot delete ledger account % with posted history; deactivate instead', OLD.id;
        END IF;
        IF NEW.accounting_book_id <> OLD.accounting_book_id
           OR COALESCE(NEW.tenant_id, '00000000-0000-0000-0000-000000000000'::uuid) <> COALESCE(OLD.tenant_id, '00000000-0000-0000-0000-000000000000'::uuid)
           OR NEW.account_code <> OLD.account_code
           OR NEW.account_type <> OLD.account_type
           OR NEW.normal_balance <> OLD.normal_balance
           OR NEW.currency <> OLD.currency THEN
            RAISE EXCEPTION 'Cannot alter structural identity/classification of ledger account % with history', OLD.id;
        END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_account_history_protection
    BEFORE UPDATE OR DELETE ON ledger_accounts
    FOR EACH ROW EXECUTE FUNCTION fn_protect_used_ledger_account();

-- ── 6. Durable Financial Posting Queue ────────────────────────
CREATE TABLE financial_posting_events (
    id                    UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    event_type            VARCHAR(60)  NOT NULL,
    source_id             UUID         NOT NULL,
    posting_purpose       VARCHAR(60)  NOT NULL DEFAULT 'PRIMARY',
    tenant_id             UUID         REFERENCES tenants(id),
    booking_id            UUID         REFERENCES booking_details(id),
    status                VARCHAR(30)  NOT NULL DEFAULT 'PENDING',
    attempt_count         INTEGER      NOT NULL DEFAULT 0,
    max_attempts          INTEGER      NOT NULL DEFAULT 10,
    next_attempt_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    lease_owner           VARCHAR(100),
    claim_token           UUID,
    lease_expires_at      TIMESTAMPTZ,
    ledger_transaction_id UUID         REFERENCES ledger_transactions(id),
    last_error_code       VARCHAR(100),
    last_error_message    TEXT,
    posted_at             TIMESTAMPTZ,
    correlation_id        VARCHAR(100),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_financial_posting_event UNIQUE (event_type, source_id, posting_purpose)
);

CREATE INDEX idx_financial_posting_claim
    ON financial_posting_events (next_attempt_at, id)
    WHERE status IN ('PENDING', 'PROCESSING');

CREATE INDEX idx_financial_posting_status_tenant
    ON financial_posting_events (status, tenant_id, created_at DESC);

-- ── 7. Immutable Financial Audit Log ──────────────────────────
CREATE TABLE financial_audit_events (
    id             UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id      UUID         REFERENCES tenants(id),
    entity_type    VARCHAR(50)  NOT NULL,
    entity_id      UUID         NOT NULL,
    event_type     VARCHAR(60)  NOT NULL,
    actor_user_id  UUID         REFERENCES users(id),
    actor_type     VARCHAR(20)  NOT NULL DEFAULT 'SYSTEM',
    amount_paise   BIGINT,
    currency       VARCHAR(3),
    details_json   TEXT,
    correlation_id VARCHAR(100),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_financial_audit_entity
    ON financial_audit_events (entity_type, entity_id, created_at DESC);

CREATE INDEX idx_financial_audit_tenant
    ON financial_audit_events (tenant_id, created_at DESC);
