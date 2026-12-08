import { apiFetch, ApiResponse } from './client';
import type { GroundAvailabilityResponse } from '@/types/availability';

export async function fetchGroundAvailability(
  groundId: string,
  date: string, // YYYY-MM-DD
): Promise<ApiResponse<GroundAvailabilityResponse>> {
  return apiFetch<GroundAvailabilityResponse>(
    `/api/v1/grounds/${groundId}/availability?date=${date}`
  );
}

export async function fetchGroundAvailabilityRange(
  groundId: string,
  from: string, // YYYY-MM-DD
  to: string,   // YYYY-MM-DD
): Promise<ApiResponse<GroundAvailabilityResponse[]>> {
  return apiFetch<GroundAvailabilityResponse[]>(
    `/api/v1/grounds/${groundId}/availability/range?from=${from}&to=${to}`
  );
}
