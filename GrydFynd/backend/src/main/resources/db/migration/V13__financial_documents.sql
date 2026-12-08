-- ============================================================
-- V13: Financial Documents, Numbering & Async PDF Worker (M9C)
-- ============================================================
-- Adds immutable financial document records, concurrency-safe
-- per-tenant yearly sequence allocation, and lease-recoverable
-- background PDF generation jobs.
-- Statutory GST invoice generation remains disabled by default.
-- ============================================================

-- ── 1. Concurrency-Safe Document Sequence Table ───────────────
CREATE TABLE financial_document_sequences (
    id            UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id     UUID        NOT NULL REFERENCES tenants(id),
    tenant_code   VARCHAR(20) NOT NULL,
    document_type VARCHAR(40) NOT NULL,
    period_key    VARCHAR(20) NOT NULL,
    last_sequence BIGINT      NOT NULL DEFAULT 0 CHECK (last_sequence >= 0),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_doc_seq_scope UNIQUE (tenant_id, document_type, period_key)
);

-- ── 2. Immutable Financial Documents ──────────────────────────
CREATE TABLE financial_documents (
    id                     UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    tenant_id              UUID         NOT NULL REFERENCES tenants(id),
    document_type          VARCHAR(40)  NOT NULL
        CHECK (document_type IN ('PAYMENT_RECEIPT', 'REFUND_RECEIPT', 'COMMISSION_STATEMENT', 'SETTLEMENT_STATEMENT', 'ADVANCE_RECEIPT', 'TAX_INVOICE', 'CREDIT_NOTE')),
    document_number        VARCHAR(60)  NOT NULL UNIQUE,
    document_status        VARCHAR(30)  NOT NULL DEFAULT 'PENDING'
        CHECK (document_status IN ('PENDING', 'GENERATING', 'GENERATED', 'FAILED', 'VOIDED')),
    is_tax_document        BOOLEAN      NOT NULL DEFAULT FALSE,
    verification_label     VARCHAR(40)  NOT NULL,
    source_event_type      VARCHAR(60)  NOT NULL,
    source_event_id        UUID         NOT NULL,
    booking_id             UUID         REFERENCES booking_details(id),
    payment_record_id      UUID         REFERENCES payment_records(id),
    refund_id              UUID         REFERENCES refunds(id),
    settlement_batch_id    UUID         REFERENCES settlement_batches(id),
    currency               VARCHAR(3)   NOT NULL DEFAULT 'INR',
    total_amount_paise     BIGINT       NOT NULL,
    document_snapshot      TEXT         NOT NULL,
    storage_reference      VARCHAR(255),
    content_checksum       VARCHAR(64),
    file_size_bytes        BIGINT,
    issued_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    generated_at           TIMESTAMPTZ,
    supersedes_document_id UUID         REFERENCES financial_documents(id),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_financial_document_source UNIQUE (document_type, source_event_type, source_event_id)
);

CREATE INDEX idx_financial_documents_tenant_type
    ON financial_documents (tenant_id, document_type, issued_at DESC);

CREATE INDEX idx_financial_documents_booking
    ON financial_documents (booking_id) WHERE booking_id IS NOT NULL;

-- ── 3. Durable Async Document Generation Jobs Queue ───────────
CREATE TABLE financial_document_jobs (
    id                    UUID         PRIMARY KEY DEFAULT uuid_generate_v4(),
    financial_document_id UUID         NOT NULL UNIQUE REFERENCES financial_documents(id),
    tenant_id             UUID         NOT NULL REFERENCES tenants(id),
    status                VARCHAR(30)  NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED', 'MANUAL_REVIEW')),
    attempt_count         INTEGER      NOT NULL DEFAULT 0,
    max_attempts          INTEGER      NOT NULL DEFAULT 5,
    next_attempt_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    lease_owner           VARCHAR(100),
    claim_token           UUID,
    lease_expires_at      TIMESTAMPTZ,
    last_error_message    TEXT,
    completed_at          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_financial_document_jobs_claim
    ON financial_document_jobs (next_attempt_at, id)
    WHERE status IN ('PENDING', 'PROCESSING');
