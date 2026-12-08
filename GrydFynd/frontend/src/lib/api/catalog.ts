import { apiFetch, ApiResponse } from './client';
import { Sport, Amenity } from '@/types/venue';

export async function fetchSports(): Promise<ApiResponse<Sport[]>> {
  return apiFetch<Sport[]>('/api/v1/sports');
}

export async function fetchAmenities(): Promise<ApiResponse<Amenity[]>> {
  return apiFetch<Amenity[]>('/api/v1/amenities');
}
