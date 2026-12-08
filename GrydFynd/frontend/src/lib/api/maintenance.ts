import { apiFetch, ApiResponse } from './client';
import type { MaintenanceBlockResponse } from '@/types/calendar';

export interface CreateMaintenancePayload {
  startTime: string;
  endTime: string;
  reason: string;
  notes?: string;
}

export interface UpdateMaintenancePayload {
  startTime?: string;
  endTime?: string;
  reason?: string;
  notes?: string;
}

export async function createMaintenanceBlock(
  groundId: string,
  payload: CreateMaintenancePayload
): Promise<ApiResponse<MaintenanceBlockResponse>> {
  return apiFetch<MaintenanceBlockResponse>(
    `/api/v1/grounds/${groundId}/maintenance-blocks`,
    {
      method: 'POST',
      body: JSON.stringify(payload),
    }
  );
}

export async function listMaintenanceBlocks(
  groundId: string,
  options?: { from?: string; to?: string; includeReleased?: boolean }
): Promise<ApiResponse<MaintenanceBlockResponse[]>> {
  const sp = new URLSearchParams();
  if (options?.from) sp.set('from', options.from);
  if (options?.to) sp.set('to', options.to);
  if (options?.includeReleased !== undefined) {
    sp.set('includeReleased', String(options.includeReleased));
  }
  const qs = sp.toString();
  return apiFetch<MaintenanceBlockResponse[]>(
    `/api/v1/grounds/${groundId}/maintenance-blocks${qs ? `?${qs}` : ''}`
  );
}

export async function updateMaintenanceBlock(
  reservationId: string,
  payload: UpdateMaintenancePayload
): Promise<ApiResponse<MaintenanceBlockResponse>> {
  return apiFetch<MaintenanceBlockResponse>(
    `/api/v1/maintenance-blocks/${reservationId}`,
    {
      method: 'PATCH',
      body: JSON.stringify(payload),
    }
  );
}

export async function releaseMaintenanceBlock(
  reservationId: string,
  reason?: string
): Promise<ApiResponse<MaintenanceBlockResponse>> {
  return apiFetch<MaintenanceBlockResponse>(
    `/api/v1/maintenance-blocks/${reservationId}`,
    {
      method: 'DELETE',
      body: JSON.stringify({ reason: reason || null }),
    }
  );
}
