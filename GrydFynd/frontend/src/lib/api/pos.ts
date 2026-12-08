import { apiFetch, ApiResponse } from './client';
import type {
  AssistedBookingResponse,
  BookingPriceQuoteResponse,
  CreateAssistedBookingPayload,
  CustomerLookupResponse,
  PosAvailabilityResponse,
  PosBookingListResponse,
  PosDailySummaryResponse,
  PosVenue,
  RecordOfflinePaymentPayload,
} from '@/types/pos';

export interface PosBookingFilterParams {
  venueId?: string;
  groundId?: string;
  source?: string;
  fromDate?: string;
  toDate?: string;
  status?: string;
  paymentStatus?: string;
  bookingReference?: string;
  page?: number;
  size?: number;
}

export async function fetchPosVenues(tenantId: string): Promise<ApiResponse<PosVenue[]>> {
  return apiFetch<PosVenue[]>(`/api/v1/tenants/${tenantId}/pos/venues`);
}

export async function fetchPosAvailability(
  tenantId: string,
  groundId: string,
  date?: string
): Promise<ApiResponse<PosAvailabilityResponse>> {
  const qs = new URLSearchParams({ groundId });
  if (date) qs.set('date', date);
  return apiFetch<PosAvailabilityResponse>(
    `/api/v1/tenants/${tenantId}/pos/availability?${qs.toString()}`
  );
}

export async function fetchPosQuote(
  tenantId: string,
  payload: { groundId: string; startTime: string; endTime: string; source?: string }
): Promise<ApiResponse<BookingPriceQuoteResponse>> {
  return apiFetch<BookingPriceQuoteResponse>(`/api/v1/tenants/${tenantId}/pos/quote`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function lookupPosCustomer(
  tenantId: string,
  payload: { customerId?: string; phone?: string }
): Promise<ApiResponse<CustomerLookupResponse>> {
  return apiFetch<CustomerLookupResponse>(
    `/api/v1/tenants/${tenantId}/pos/customers/lookup`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    }
  );
}

export async function createAssistedBooking(
  tenantId: string,
  payload: CreateAssistedBookingPayload,
  idempotencyKey: string
): Promise<ApiResponse<AssistedBookingResponse>> {
  return apiFetch<AssistedBookingResponse>(`/api/v1/tenants/${tenantId}/pos/bookings`, {
    method: 'POST',
    headers: { 'Idempotency-Key': idempotencyKey },
    body: JSON.stringify(payload),
  });
}

export async function fetchPosBookings(
  tenantId: string,
  filters: PosBookingFilterParams = {}
): Promise<ApiResponse<PosBookingListResponse>> {
  const qs = new URLSearchParams();
  if (filters.venueId) qs.set('venueId', filters.venueId);
  if (filters.groundId) qs.set('groundId', filters.groundId);
  if (filters.source) qs.set('source', filters.source);
  if (filters.fromDate) qs.set('fromDate', filters.fromDate);
  if (filters.toDate) qs.set('toDate', filters.toDate);
  if (filters.status) qs.set('status', filters.status);
  if (filters.paymentStatus) qs.set('paymentStatus', filters.paymentStatus);
  if (filters.bookingReference) qs.set('bookingReference', filters.bookingReference);
  qs.set('page', String(filters.page ?? 0));
  qs.set('size', String(filters.size ?? 20));
  return apiFetch<PosBookingListResponse>(
    `/api/v1/tenants/${tenantId}/pos/bookings?${qs.toString()}`
  );
}

export async function fetchPosBookingDetail(
  tenantId: string,
  bookingId: string
): Promise<ApiResponse<AssistedBookingResponse>> {
  return apiFetch<AssistedBookingResponse>(
    `/api/v1/tenants/${tenantId}/pos/bookings/${bookingId}`
  );
}

export async function previewPosCancellation(
  tenantId: string,
  bookingId: string,
  reasonCode: string = 'VENUE_REQUESTED'
) {
  return apiFetch<import('@/types/payment').CancellationPreviewResponse>(
    `/api/v1/tenants/${tenantId}/pos/bookings/${bookingId}/cancellation-preview`,
    {
      method: 'POST',
      body: JSON.stringify({ reasonCode }),
    }
  );
}

export async function cancelPosBooking(
  tenantId: string,
  bookingId: string,
  payload: {
    reason?: string;
    notes?: string;
    reasonCode?: string;
    expectedRefundPaise?: number;
    idempotencyKey?: string;
  }
): Promise<ApiResponse<AssistedBookingResponse>> {
  return apiFetch<AssistedBookingResponse>(
    `/api/v1/tenants/${tenantId}/pos/bookings/${bookingId}/cancel`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    }
  );
}

export async function recordOfflinePayment(
  tenantId: string,
  bookingId: string,
  payload: RecordOfflinePaymentPayload,
  idempotencyKey: string
): Promise<ApiResponse<AssistedBookingResponse>> {
  return apiFetch<AssistedBookingResponse>(
    `/api/v1/tenants/${tenantId}/pos/bookings/${bookingId}/payments`,
    {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(payload),
    }
  );
}

export async function fetchPosDailySummary(
  tenantId: string,
  venueId?: string,
  date?: string
): Promise<ApiResponse<PosDailySummaryResponse>> {
  const qs = new URLSearchParams();
  if (venueId) qs.set('venueId', venueId);
  if (date) qs.set('date', date);
  const query = qs.toString();
  return apiFetch<PosDailySummaryResponse>(
    `/api/v1/tenants/${tenantId}/pos/summary${query ? `?${query}` : ''}`
  );
}
