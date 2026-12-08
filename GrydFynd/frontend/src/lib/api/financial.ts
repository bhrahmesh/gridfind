import { apiFetch, getAccessToken, getApiBaseUrl, type ApiResponse } from '@/lib/api/client';
import type {
  AccountingIntegrityReport,
  BackfillReport,
  CommissionPolicyDto,
  CommissionSnapshotDto,
  FinancialDocumentDto,
  FinancialPostingEventDto,
  LedgerAccountDto,
  LedgerTransactionDto,
  OwnerBalanceSummary,
  PagedResponse,
  SettlementAccrualDto,
  SettlementBatchDto,
  TrialBalanceReport,
} from '@/types/financial';

// ── Booking / Customer Documents ──────────────────────────────────────────────

export function fetchBookingDocuments(bookingId: string): Promise<ApiResponse<FinancialDocumentDto[]>> {
  return apiFetch<FinancialDocumentDto[]>(`/api/v1/bookings/${bookingId}/documents`);
}

export function fetchFinancialDocument(documentId: string): Promise<ApiResponse<FinancialDocumentDto>> {
  return apiFetch<FinancialDocumentDto>(`/api/v1/documents/${documentId}`);
}

export async function downloadFinancialDocumentPdf(
  documentId: string,
  documentNumber: string
): Promise<{ ok: true } | { ok: false; error: string }> {
  try {
    const token = getAccessToken();
    const headers: Record<string, string> = {};
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const resp = await fetch(`${getApiBaseUrl()}/api/v1/documents/${documentId}/download`, {
      method: 'GET',
      headers,
      credentials: 'include',
    });
    if (!resp.ok) {
      let msg = `HTTP ${resp.status}`;
      try {
        const j = await resp.json();
        if (j?.message) msg = j.message;
      } catch {
        // non-json error body
      }
      return { ok: false, error: msg };
    }
    const blob = await resp.blob();
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${documentNumber}.pdf`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => window.URL.revokeObjectURL(url), 1000);
    return { ok: true };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'PDF download failed' };
  }
}

// ── Tenant Owner Finance & Settlement Views ───────────────────────────────────

export function fetchOwnerBalances(tenantId: string, currency = 'INR'): Promise<ApiResponse<OwnerBalanceSummary>> {
  return apiFetch<OwnerBalanceSummary>(
    `/api/v1/tenants/${tenantId}/finance/balances?currency=${encodeURIComponent(currency)}`
  );
}

export function fetchTenantCommissionPolicies(tenantId: string): Promise<ApiResponse<CommissionPolicyDto[]>> {
  return apiFetch<CommissionPolicyDto[]>(`/api/v1/tenants/${tenantId}/finance/commission-policies`);
}

export function fetchTenantCommissionStatements(
  tenantId: string,
  page = 0,
  size = 20
): Promise<ApiResponse<PagedResponse<CommissionSnapshotDto>>> {
  return apiFetch<PagedResponse<CommissionSnapshotDto>>(
    `/api/v1/tenants/${tenantId}/finance/commission-statements?page=${page}&size=${size}`
  );
}

export function fetchTenantSettlementAccruals(
  tenantId: string,
  params?: { status?: string; page?: number; size?: number }
): Promise<ApiResponse<PagedResponse<SettlementAccrualDto>>> {
  const sp = new URLSearchParams();
  if (params?.status) sp.set('status', params.status);
  sp.set('page', String(params?.page ?? 0));
  sp.set('size', String(params?.size ?? 25));
  return apiFetch<PagedResponse<SettlementAccrualDto>>(
    `/api/v1/tenants/${tenantId}/finance/settlement-accruals?${sp.toString()}`
  );
}

export function fetchTenantSettlementBatches(
  tenantId: string,
  page = 0,
  size = 20
): Promise<ApiResponse<PagedResponse<SettlementBatchDto>>> {
  return apiFetch<PagedResponse<SettlementBatchDto>>(
    `/api/v1/tenants/${tenantId}/finance/settlement-batches?page=${page}&size=${size}`
  );
}

export function fetchTenantFinancialDocuments(
  tenantId: string,
  params?: { documentType?: string; status?: string; page?: number; size?: number }
): Promise<ApiResponse<PagedResponse<FinancialDocumentDto>>> {
  const sp = new URLSearchParams();
  if (params?.documentType) sp.set('documentType', params.documentType);
  if (params?.status) sp.set('status', params.status);
  sp.set('page', String(params?.page ?? 0));
  sp.set('size', String(params?.size ?? 25));
  return apiFetch<PagedResponse<FinancialDocumentDto>>(
    `/api/v1/tenants/${tenantId}/finance/documents?${sp.toString()}`
  );
}

export function generateCommissionStatementDoc(
  tenantId: string,
  snapshotId: string
): Promise<ApiResponse<FinancialDocumentDto>> {
  return apiFetch<FinancialDocumentDto>(
    `/api/v1/tenants/${tenantId}/finance/documents/commission-statement/${snapshotId}`,
    { method: 'POST' }
  );
}

export function generateSettlementStatementDoc(
  tenantId: string,
  batchId: string
): Promise<ApiResponse<FinancialDocumentDto>> {
  return apiFetch<FinancialDocumentDto>(
    `/api/v1/tenants/${tenantId}/finance/documents/settlement-statement/${batchId}`,
    { method: 'POST' }
  );
}

// ── Admin & Finance Ledger / Trial Balance / Batch / Posting Operations ──────

export function fetchLedgerAccounts(params?: {
  tenantId?: string;
  currency?: string;
}): Promise<ApiResponse<LedgerAccountDto[]>> {
  const sp = new URLSearchParams();
  if (params?.tenantId) sp.set('tenantId', params.tenantId);
  if (params?.currency) sp.set('currency', params.currency);
  const qs = sp.toString();
  return apiFetch<LedgerAccountDto[]>(`/api/v1/admin/finance/ledger/accounts${qs ? `?${qs}` : ''}`);
}

export function fetchLedgerTransactions(params?: {
  tenantId?: string;
  currency?: string;
  transactionType?: string;
  sourceEventType?: string;
  page?: number;
  size?: number;
}): Promise<ApiResponse<PagedResponse<LedgerTransactionDto>>> {
  const sp = new URLSearchParams();
  if (params?.tenantId) sp.set('tenantId', params.tenantId);
  if (params?.currency) sp.set('currency', params.currency);
  if (params?.transactionType) sp.set('transactionType', params.transactionType);
  if (params?.sourceEventType) sp.set('sourceEventType', params.sourceEventType);
  sp.set('page', String(params?.page ?? 0));
  sp.set('size', String(params?.size ?? 25));
  return apiFetch<PagedResponse<LedgerTransactionDto>>(
    `/api/v1/admin/finance/ledger/transactions?${sp.toString()}`
  );
}

export function fetchTrialBalance(params?: {
  tenantId?: string;
  currency?: string;
}): Promise<ApiResponse<TrialBalanceReport>> {
  const sp = new URLSearchParams();
  if (params?.tenantId) sp.set('tenantId', params.tenantId);
  sp.set('currency', params?.currency ?? 'INR');
  return apiFetch<TrialBalanceReport>(`/api/v1/admin/finance/ledger/trial-balance?${sp.toString()}`);
}

export function fetchAccountingIntegrityReport(params?: {
  tenantId?: string;
  currency?: string;
}): Promise<ApiResponse<AccountingIntegrityReport>> {
  const sp = new URLSearchParams();
  if (params?.tenantId) sp.set('tenantId', params.tenantId);
  sp.set('currency', params?.currency ?? 'INR');
  return apiFetch<AccountingIntegrityReport>(`/api/v1/admin/finance/accounting-reconciliation?${sp.toString()}`);
}

export function fetchPostingEvents(params?: {
  tenantId?: string;
  status?: string;
  page?: number;
  size?: number;
}): Promise<ApiResponse<PagedResponse<FinancialPostingEventDto>>> {
  const sp = new URLSearchParams();
  if (params?.tenantId) sp.set('tenantId', params.tenantId);
  if (params?.status) sp.set('status', params.status);
  sp.set('page', String(params?.page ?? 0));
  sp.set('size', String(params?.size ?? 25));
  return apiFetch<PagedResponse<FinancialPostingEventDto>>(
    `/api/v1/admin/finance/posting-events?${sp.toString()}`
  );
}

export function runPostingWorker(): Promise<ApiResponse<{ processedCount: number; executedAt: string }>> {
  return apiFetch<{ processedCount: number; executedAt: string }>(`/api/v1/admin/finance/posting-events/run`, {
    method: 'POST',
  });
}

export function retryPostingEvent(eventId: string): Promise<ApiResponse<FinancialPostingEventDto>> {
  return apiFetch<FinancialPostingEventDto>(`/api/v1/admin/finance/posting-events/${eventId}/retry`, {
    method: 'POST',
  });
}

export function runDocumentJobsWorker(): Promise<ApiResponse<{ processedCount: number; executedAt: string }>> {
  return apiFetch<{ processedCount: number; executedAt: string }>(`/api/v1/admin/finance/documents/jobs/run`, {
    method: 'POST',
  });
}

export function retryFinancialDocument(documentId: string): Promise<ApiResponse<FinancialDocumentDto>> {
  return apiFetch<FinancialDocumentDto>(`/api/v1/admin/finance/documents/${documentId}/retry`, {
    method: 'POST',
  });
}

export function markSettlementAccrualEligible(
  accrualId: string,
  reason?: string
): Promise<ApiResponse<SettlementAccrualDto>> {
  const qs = reason ? `?reason=${encodeURIComponent(reason)}` : '';
  return apiFetch<SettlementAccrualDto>(`/api/v1/admin/finance/settlement-accruals/${accrualId}/mark-eligible${qs}`, {
    method: 'POST',
  });
}

export function prepareSettlementBatch(payload: {
  tenantId: string;
  currency?: string;
  accrualIds?: string[];
  notes?: string;
}): Promise<ApiResponse<SettlementBatchDto>> {
  return apiFetch<SettlementBatchDto>(`/api/v1/admin/finance/settlement-batches`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function submitSettlementBatchForReview(batchId: string): Promise<ApiResponse<SettlementBatchDto>> {
  return apiFetch<SettlementBatchDto>(`/api/v1/admin/finance/settlement-batches/${batchId}/review`, {
    method: 'POST',
  });
}

export function approveSettlementBatch(
  batchId: string,
  reviewNotes?: string
): Promise<ApiResponse<SettlementBatchDto>> {
  return apiFetch<SettlementBatchDto>(`/api/v1/admin/finance/settlement-batches/${batchId}/approve`, {
    method: 'POST',
    body: JSON.stringify({ reviewNotes: reviewNotes || undefined }),
  });
}

export function cancelSettlementBatch(
  batchId: string,
  reason?: string
): Promise<ApiResponse<SettlementBatchDto>> {
  const qs = reason ? `?reason=${encodeURIComponent(reason)}` : '';
  return apiFetch<SettlementBatchDto>(`/api/v1/admin/finance/settlement-batches/${batchId}/cancel${qs}`, {
    method: 'POST',
  });
}

export function runHistoricalBackfill(params: {
  dryRun: boolean;
  tenantId?: string;
}): Promise<ApiResponse<BackfillReport>> {
  const sp = new URLSearchParams();
  sp.set('dryRun', String(params.dryRun));
  if (params.tenantId) sp.set('tenantId', params.tenantId);
  return apiFetch<BackfillReport>(`/api/v1/admin/finance/backfill?${sp.toString()}`, { method: 'POST' });
}
