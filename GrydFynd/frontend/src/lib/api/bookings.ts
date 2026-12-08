// ── Booking API Client ────────────────────────────────────────────────────────

import { apiFetch, ApiResponse } from './client';
import type { BookingResponse, BookingListResponse, CreateHoldRequest } from '@/types/booking';

/**
 * Creates a booking hold. Requires Idempotency-Key header.
 */
export async function createHold(
  request: CreateHoldRequest,
  idempotencyKey: string
): Promise<ApiResponse<BookingResponse>> {
  return apiFetch<BookingResponse>('/api/v1/bookings/holds', {
    method: 'POST',
    headers: { 'Idempotency-Key': idempotencyKey },
    body: JSON.stringify(request),
  });
}

/**
 * Confirms a held booking (dev-only).
 */
export async function confirmBooking(bookingId: string): Promise<ApiResponse<BookingResponse>> {
  return apiFetch<BookingResponse>(`/api/v1/bookings/${bookingId}/confirm`, {
    method: 'POST',
  });
}

/**
 * Cancels a HELD or CONFIRMED booking.
 */
export async function cancelBooking(
  bookingId: string,
  reason?: string,
  options?: {
    reasonCode?: string;
    expectedRefundPaise?: number;
    idempotencyKey?: string;
  }
): Promise<ApiResponse<BookingResponse>> {
  return apiFetch<BookingResponse>(`/api/v1/bookings/${bookingId}/cancel`, {
    method: 'POST',
    body: JSON.stringify({
      reason: reason ?? null,
      reasonCode: options?.reasonCode ?? undefined,
      expectedRefundPaise: options?.expectedRefundPaise ?? undefined,
      idempotencyKey: options?.idempotencyKey ?? undefined,
    }),
  });
}

/**
 * Returns the authenticated user's booking history.
 */
export async function fetchMyBookings(
  page = 0,
  size = 20
): Promise<ApiResponse<BookingListResponse>> {
  return apiFetch<BookingListResponse>(`/api/v1/bookings/me?page=${page}&size=${size}`);
}

/**
 * Returns a single booking's full detail.
 */
export async function fetchBookingDetail(bookingId: string): Promise<ApiResponse<BookingResponse>> {
  return apiFetch<BookingResponse>(`/api/v1/bookings/${bookingId}`);
}
