import { apiFetch, ApiResponse } from './client';
import { Tenant, TenantMember, RoleType } from '@/types/auth';

export async function createTenantApi(payload: {
  businessName: string;
  businessEmail?: string;
  businessPhone?: string;
  city: string;
  state: string;
}): Promise<ApiResponse<Tenant>> {
  return apiFetch<Tenant>('/api/v1/tenants', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function getTenantApi(tenantId: string): Promise<ApiResponse<Tenant>> {
  return apiFetch<Tenant>(`/api/v1/tenants/${tenantId}`);
}

export async function getTenantMembersApi(tenantId: string): Promise<ApiResponse<TenantMember[]>> {
  return apiFetch<TenantMember[]>(`/api/v1/tenants/${tenantId}/members`);
}

export async function addStaffApi(
  tenantId: string,
  payload: { email: string; role: RoleType }
): Promise<ApiResponse<TenantMember>> {
  return apiFetch<TenantMember>(`/api/v1/tenants/${tenantId}/members`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function revokeStaffApi(
  tenantId: string,
  userId: string
): Promise<ApiResponse<{ message: string }>> {
  return apiFetch<{ message: string }>(`/api/v1/tenants/${tenantId}/members/${userId}`, {
    method: 'DELETE',
  });
}
