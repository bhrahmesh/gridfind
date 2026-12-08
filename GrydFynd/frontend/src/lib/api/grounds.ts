import { apiFetch, ApiResponse } from './client';
import { Ground, PricingRule, GroundStatus, GroundType, PricingRuleType } from '@/types/venue';

export async function fetchVenueGrounds(venueId: string): Promise<ApiResponse<Ground[]>> {
  return apiFetch<Ground[]>(`/api/v1/venues/${venueId}/grounds`);
}

export async function fetchGround(groundId: string): Promise<ApiResponse<Ground>> {
  return apiFetch<Ground>(`/api/v1/grounds/${groundId}`);
}

export async function createGround(
  venueId: string,
  payload: {
    name: string;
    sportId: string;
    description?: string;
    groundType?: GroundType;
    surfaceType?: string;
    capacity: number;
  }
): Promise<ApiResponse<Ground>> {
  return apiFetch<Ground>(`/api/v1/venues/${venueId}/grounds`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function updateGround(
  groundId: string,
  payload: {
    name?: string;
    sportId?: string;
    description?: string;
    groundType?: GroundType;
    surfaceType?: string;
    capacity?: number;
  }
): Promise<ApiResponse<Ground>> {
  return apiFetch<Ground>(`/api/v1/grounds/${groundId}`, {
    method: 'PATCH',
    body: JSON.stringify(payload),
  });
}

export async function updateGroundStatus(
  groundId: string,
  status: GroundStatus
): Promise<ApiResponse<Ground>> {
  return apiFetch<Ground>(`/api/v1/grounds/${groundId}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status }),
  });
}

export async function fetchPricingRules(groundId: string): Promise<ApiResponse<PricingRule[]>> {
  return apiFetch<PricingRule[]>(`/api/v1/grounds/${groundId}/pricing-rules`);
}

export async function createPricingRule(
  groundId: string,
  payload: {
    ruleName: string;
    ruleType: PricingRuleType;
    sportId?: string;
    dayOfWeek?: number | null;
    startTime: string;
    endTime: string;
    pricePaise: number;
    priority?: number;
  }
): Promise<ApiResponse<PricingRule>> {
  return apiFetch<PricingRule>(`/api/v1/grounds/${groundId}/pricing-rules`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export async function deactivatePricingRule(ruleId: string): Promise<ApiResponse<PricingRule>> {
  return apiFetch<PricingRule>(`/api/v1/pricing-rules/${ruleId}`, {
    method: 'DELETE',
  });
}
