import { apiFetch, ApiResponse } from './client';
import type {
  CancellationPolicyConfig,
  CancellationPreviewResponse,
  CancellationReasonCode,
  PaymentCorrectionItem,
  PaymentCorrectionType,
  ReconciliationCaseItem,
  ReconciliationMetricsResponse,
  RefundDetailResponse,
  RefundItem,
  RefundReason,
  RefundStatus,
} from '@/types/payment';

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export async function previewCustomerCancellation(
  bookingId: string,
  reasonCode: CancellationReasonCode = 'CUSTOMER_REQUESTED'
): Promise<ApiResponse<CancellationPreviewResponse>> {
  return apiFetch<CancellationPreviewResponse>(`/api/v1/bookings/${bookingId}/cancellation-preview`, {
    method: 'POST',
    body: JSON.stringify({ reasonCode }),
  });
}

export async function previewTenantCancellation(
  tenantId: string,
  reservationId: string,
  reasonCode: CancellationReasonCode = 'VENUE_REQUESTED'
): Promise<ApiResponse<CancellationPreviewResponse>> {
  return apiFetch<CancellationPreviewResponse>(
    `/api/v1/tenants/${tenantId}/calendar/events/${reservationId}/cancellation-preview`,
    {
      method: 'POST',
      body: JSON.stringify({ reasonCode }),
    }
  );
}

export async function fetchBookingRefunds(bookingId: string): Promise<ApiResponse<RefundItem[]>> {
  return apiFetch<RefundItem[]>(`/api/v1/bookings/${bookingId}/refunds`);
}

export async function fetchTenantRefunds(
  tenantId: string,
  params: {
    venueId?: string;
    groundId?: string;
    status?: RefundStatus | '';
    reason?: RefundReason | '';
    method?: string;
    from?: string;
    to?: string;
    page?: number;
    size?: number;
  } = {}
): Promise<ApiResponse<PageResponse<RefundItem>>> {
  const sp = new URLSearchParams();
  if (params.venueId) sp.set('venueId', params.venueId);
  if (params.groundId) sp.set('groundId', params.groundId);
  if (params.status) sp.set('status', params.status);
  if (params.reason) sp.set('reason', params.reason);
  if (params.method) sp.set('method', params.method);
  if (params.from) sp.set('from', params.from);
  if (params.to) sp.set('to', params.to);
  sp.set('page', String(params.page ?? 0));
  sp.set('size', String(params.size ?? 20));
  return apiFetch<PageResponse<RefundItem>>(`/api/v1/tenants/${tenantId}/refunds?${sp.toString()}`);
}

export async function fetchTenantRefundDetail(
  tenantId: string,
  refundId: string
): Promise<ApiResponse<RefundDetailResponse>> {
  return apiFetch<RefundDetailResponse>(`/api/v1/tenants/${tenantId}/refunds/${refundId}`);
}

export async function createGatewayRefund(
  tenantId: string,
  payload: {
    bookingId: string;
    paymentRecordId: string;
    amountPaise: number;
    reason?: RefundReason;
    notes?: string;
    dispatchImmediately?: boolean;
  },
  idempotencyKey?: string
): Promise<ApiResponse<RefundItem>> {
  const headers: Record<string, string> = {};
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  return apiFetch<RefundItem>(`/api/v1/tenants/${tenantId}/refunds/gateway`, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
  });
}

export async function recordOfflineRefund(
  tenantId: string,
  payload: {
    bookingId: string;
    paymentRecordId: string;
    amountPaise: number;
    method: 'CASH' | 'UPI_OFFLINE';
    reason?: RefundReason;
    externalTransactionRef?: string;
    paidAt?: string;
    notes?: string;
  },
  idempotencyKey?: string
): Promise<ApiResponse<RefundItem>> {
  const headers: Record<string, string> = {};
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  return apiFetch<RefundItem>(`/api/v1/tenants/${tenantId}/refunds/offline`, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
  });
}

export async function settleOfflineRefund(
  tenantId: string,
  refundId: string,
  payload: {
    method?: 'CASH' | 'UPI_OFFLINE';
    externalTransactionRef?: string;
    paidAt?: string;
    notes?: string;
  }
): Promise<ApiResponse<RefundItem>> {
  return apiFetch<RefundItem>(`/api/v1/tenants/${tenantId}/refunds/${refundId}/settle-offline`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function retryFailedRefund(
  tenantId: string,
  refundId: string,
  payload: { notes?: string; dispatchImmediately?: boolean } = {}
): Promise<ApiResponse<RefundItem>> {
  return apiFetch<RefundItem>(`/api/v1/tenants/${tenantId}/refunds/${refundId}/retry`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function reconcileRefund(
  tenantId: string,
  refundId: string
): Promise<ApiResponse<RefundItem>> {
  return apiFetch<RefundItem>(`/api/v1/tenants/${tenantId}/refunds/${refundId}/reconcile`, {
    method: 'POST',
  });
}

export async function recordPaymentCorrection(
  tenantId: string,
  paymentRecordId: string,
  payload: {
    correctionType: PaymentCorrectionType;
    correctionDeltaPaise: number;
    reason: string;
  },
  idempotencyKey?: string
): Promise<ApiResponse<PaymentCorrectionItem>> {
  const headers: Record<string, string> = {};
  if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
  return apiFetch<PaymentCorrectionItem>(
    `/api/v1/tenants/${tenantId}/payments/${paymentRecordId}/corrections`,
    {
      method: 'POST',
      headers,
      body: JSON.stringify(payload),
    }
  );
}

export async function fetchBookingCorrections(
  tenantId: string,
  bookingId: string
): Promise<ApiResponse<PaymentCorrectionItem[]>> {
  return apiFetch<PaymentCorrectionItem[]>(
    `/api/v1/tenants/${tenantId}/bookings/${bookingId}/corrections`
  );
}

export async function fetchTenantCancellationPolicy(
  tenantId: string
): Promise<ApiResponse<CancellationPolicyConfig>> {
  return apiFetch<CancellationPolicyConfig>(`/api/v1/tenants/${tenantId}/cancellation-policy`);
}

export async function updateTenantCancellationPolicy(
  tenantId: string,
  payload: {
    policyName?: string;
    tier1MinHours: number;
    tier1RefundBps: number;
    tier2MinHours: number;
    tier2RefundBps: number;
    tier3RefundBps: number;
    venueForcedRefundBps: number;
    calculationBasis: 'COLLECTED_PERCENT' | 'BOOKING_VALUE_FEE';
    allocationStrategy: 'GATEWAY_FIRST_MOST_RECENT' | 'MOST_RECENT_FIRST' | 'PROPORTIONAL';
  }
): Promise<ApiResponse<CancellationPolicyConfig>> {
  return apiFetch<CancellationPolicyConfig>(`/api/v1/tenants/${tenantId}/cancellation-policy`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export async function fetchReconciliationMetrics(
  tenantId?: string
): Promise<ApiResponse<ReconciliationMetricsResponse>> {
  const qs = tenantId ? `?tenantId=${encodeURIComponent(tenantId)}` : '';
  return apiFetch<ReconciliationMetricsResponse>(`/api/v1/admin/finance/reconciliation/metrics${qs}`);
}

export async function fetchReconciliationCases(
  params: { tenantId?: string; status?: string; page?: number; size?: number } = {}
): Promise<ApiResponse<PageResponse<ReconciliationCaseItem>>> {
  const sp = new URLSearchParams();
  if (params.tenantId) sp.set('tenantId', params.tenantId);
  if (params.status) sp.set('status', params.status);
  sp.set('page', String(params.page ?? 0));
  sp.set('size', String(params.size ?? 20));
  return apiFetch<PageResponse<ReconciliationCaseItem>>(
    `/api/v1/admin/finance/reconciliation/cases?${sp.toString()}`
  );
}

export async function acknowledgeReconciliationCase(
  caseId: string
): Promise<ApiResponse<ReconciliationCaseItem>> {
  return apiFetch<ReconciliationCaseItem>(
    `/api/v1/admin/finance/reconciliation/cases/${caseId}/acknowledge`,
    { method: 'POST' }
  );
}

export async function retryReconciliationCaseWork(
  caseId: string
): Promise<ApiResponse<ReconciliationCaseItem>> {
  return apiFetch<ReconciliationCaseItem>(
    `/api/v1/admin/finance/reconciliation/cases/${caseId}/retry-work`,
    { method: 'POST' }
  );
}

export async function resolveReconciliationCase(
  caseId: string,
  payload: { resolutionNotes: string; adminOverride?: boolean }
): Promise<ApiResponse<ReconciliationCaseItem>> {
  return apiFetch<ReconciliationCaseItem>(
    `/api/v1/admin/finance/reconciliation/cases/${caseId}/resolve`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    }
  );
}

export async function runReconciliationWorker(
  tenantId?: string
): Promise<ApiResponse<{ processedWorkCount: number; executedAt: string }>> {
  const qs = tenantId ? `?tenantId=${encodeURIComponent(tenantId)}` : '';
  return apiFetch(`/api/v1/admin/finance/reconciliation/run${qs}`, { method: 'POST' });
}

export async function executeCompensation(
  compensationId: string
): Promise<ApiResponse<RefundItem>> {
  return apiFetch<RefundItem>(
    `/api/v1/admin/finance/reconciliation/compensations/${compensationId}/execute`,
    { method: 'POST' }
  );
}
