import { apiFetch, ApiResponse } from './client';
import { AuthResponse, UserSummary } from '@/types/auth';

export async function registerApi(payload: {
  fullName: string;
  email: string;
  password: string;
}): Promise<ApiResponse<UserSummary>> {
  return apiFetch<UserSummary>('/api/v1/auth/register', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function loginApi(payload: {
  email: string;
  password: string;
}): Promise<ApiResponse<AuthResponse>> {
  return apiFetch<AuthResponse>('/api/v1/auth/login', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function refreshApi(): Promise<ApiResponse<AuthResponse>> {
  return apiFetch<AuthResponse>('/api/v1/auth/refresh', {
    method: 'POST',
  });
}

export async function logoutApi(): Promise<ApiResponse<{ message: string }>> {
  return apiFetch<{ message: string }>('/api/v1/auth/logout', {
    method: 'POST',
  });
}
