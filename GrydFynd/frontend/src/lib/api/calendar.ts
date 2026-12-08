import { apiFetch, ApiResponse } from './client';
import type {
  CalendarEventDetail,
  CalendarQueryParams,
  CalendarResponse,
  CalendarSummary,
} from '@/types/calendar';

function buildCalendarQueryString(params: CalendarQueryParams): string {
  const sp = new URLSearchParams();
  if (params.venueId) sp.set('venueId', params.venueId);
  sp.set('from', params.from);
  sp.set('to', params.to);
  if (params.groundIds && params.groundIds.length > 0) {
    sp.set('groundIds', params.groundIds.join(','));
  }
  if (params.sportIds && params.sportIds.length > 0) {
    sp.set('sportIds', params.sportIds.join(','));
  }
  if (params.statuses && params.statuses.length > 0) {
    sp.set('statuses', params.statuses.join(','));
  }
  if (params.sources && params.sources.length > 0) {
    sp.set('sources', params.sources.join(','));
  }
  return sp.toString();
}

export async function fetchOwnerCalendar(
  tenantId: string,
  params: CalendarQueryParams,
  signal?: AbortSignal
): Promise<ApiResponse<CalendarResponse>> {
  const qs = buildCalendarQueryString(params);
  return apiFetch<CalendarResponse>(`/api/v1/tenants/${tenantId}/calendar?${qs}`, {
    signal,
  });
}

export async function fetchCalendarSummary(
  tenantId: string,
  params: CalendarQueryParams,
  signal?: AbortSignal
): Promise<ApiResponse<CalendarSummary>> {
  const qs = buildCalendarQueryString(params);
  return apiFetch<CalendarSummary>(
    `/api/v1/tenants/${tenantId}/calendar/summary?${qs}`,
    { signal }
  );
}

export async function fetchCalendarEventDetail(
  tenantId: string,
  reservationId: string
): Promise<ApiResponse<CalendarEventDetail>> {
  return apiFetch<CalendarEventDetail>(
    `/api/v1/tenants/${tenantId}/calendar/events/${reservationId}`
  );
}

export async function cancelCalendarReservation(
  tenantId: string,
  reservationId: string,
  payload: {
    reason?: string;
    notes?: string;
    reasonCode?: string;
    expectedRefundPaise?: number;
    idempotencyKey?: string;
  }
): Promise<ApiResponse<CalendarEventDetail>> {
  return apiFetch<CalendarEventDetail>(
    `/api/v1/tenants/${tenantId}/calendar/events/${reservationId}/cancel`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    }
  );
}
