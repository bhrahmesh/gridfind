# Financial Documents & Sequential Numbering Engine (M9C)

## 1. Document Types & Tax Guardrail
Supported document types (`V13__financial_documents.sql`):
- `PAYMENT_RECEIPT`: Generated automatically on `RECORDED` payment confirmation.
- `REFUND_RECEIPT`: Generated automatically only when a refund reaches terminal `PROCESSED` (never for pending/failed refunds).
- `COMMISSION_STATEMENT`: On-demand per commission snapshot via `/api/v1/tenants/{tenantId}/finance/documents/commission-statement/{snapshotId}`.
- `SETTLEMENT_STATEMENT`: On-demand per settlement batch via `/api/v1/tenants/{tenantId}/finance/documents/settlement-statement/{batchId}`.
- `TAX_INVOICE` / `CREDIT_NOTE` / `ADVANCE_RECEIPT`: **Strictly disabled** by default (`grydfynd.financial.tax-invoicing-enabled=false`); `DocumentGenerationService.requestTaxInvoiceIfEnabled` rejects tax invoice requests until commercial/GST configuration is approved. All issued PDFs display a prominent non-tax acknowledgement notice (`is_tax_document = FALSE`).

## 2. Concurrency-Safe Sequential Numbering
- `DocumentNumberService` uses PostgreSQL atomic upsert (`INSERT ... ON CONFLICT (tenant_id, document_type, period_key) DO UPDATE SET last_sequence = last_sequence + 1 RETURNING last_sequence`).
- Tenant discriminator (`deriveTenantCode(tenant)`) combines a 4-character normalized prefix with a 6-character tenant UUID hash (e.g., `GF-DEMO1A2B3C-RCPT-2026-000001`), preventing cross-tenant collisions under the global unique `document_number` constraint.
- Failed jobs preserve the originally allocated `document_number`; `POST /api/v1/admin/finance/documents/{documentId}/retry` regenerates the PDF without allocating a duplicate number.

## 3. Immutable Snapshot & PDFBox Rendering
- Snapshot JSON (`document_snapshot`) captures merchant name/city/state, booking reference, ground & slot times, payment/refund verification label (`GATEWAY_VERIFIED`, `STAFF_RECORDED`, `SIMULATED_DEV`), integer paise & INR display amounts, and payout/non-tax disclosures at issuance time.
- `PdfGenerationService` renders clean multi-line word-wrapped A4 PDFs via Apache PDFBox 3 (`org.apache.pdfbox:pdfbox:3.0.3`, Apache 2.0) and persists SHA-256 checksums + file sizes via `LocalDocumentStorageService` outside protected paths using atomic temp-file writes.
- Downloads enforce customer-owner or tenant-finance authorization (`403 Forbidden` on IDOR attempts).
