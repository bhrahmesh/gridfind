import { apiFetch, ApiResponse } from './client';
import { UserSummary } from '@/types/auth';

export async function getCurrentUserApi(): Promise<ApiResponse<UserSummary>> {
  return apiFetch<UserSummary>('/api/v1/users/me');
}

export async function updateProfileApi(payload: {
  fullName?: string;
  phone?: string;
}): Promise<ApiResponse<UserSummary>> {
  return apiFetch<UserSummary>('/api/v1/users/me', {
    method: 'PATCH',
    body: JSON.stringify(payload),
  });
}
