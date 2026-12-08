import { getApiBaseUrl } from './client';
// Discovery API client

export interface SportDto {
  id: string;
  name: string;
  code: string;
  icon: string | null;
  sortOrder: number;
}

export interface AmenityDto {
  id: string;
  name: string;
  code: string;
  icon: string | null;
  sortOrder: number;
}

export interface VenueSummaryDto {
  venueId: string;
  venueName: string;
  slug: string;
  description: string | null;
  city: string;
  state: string;
  addressLine1: string;
  coverImageUrl: string | null;
  supportedSports: string[];
  amenities: string[];
  eligibleGroundCount: number;
  startingPricePaise: number | null;
  startingPriceDisplay: string | null;
  currency: string;
  distanceMeters: number | null;
  latitude: number | null;
  longitude: number | null;
  availabilityNote: string | null;
}

export interface PublicGroundDto {
  groundId: string;
  name: string;
  sport: string;
  sportCode: string;
  sportIcon: string | null;
  description: string | null;
  groundType: string;
  surfaceType: string | null;
  capacity: number;
  slotDurationMinutes: number;
  startingPricePaise: number | null;
  startingPriceDisplay: string | null;
}

export interface VenueDetailDto {
  venueId: string;
  venueName: string;
  slug: string;
  description: string | null;
  addressLine1: string;
  addressLine2: string | null;
  city: string;
  state: string;
  postalCode: string;
  contactPhone: string | null;
  timezone: string;
  coverImageUrl: string | null;
  galleryImages: string[];
  supportedSports: string[];
  amenities: string[];
  grounds: PublicGroundDto[];
  latitude: number | null;
  longitude: number | null;
  currency: string;
}

export interface DiscoveryPageResponse {
  venues: VenueSummaryDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  searchMode: 'GENERAL' | 'AVAILABILITY_AWARE';
}

export type SortMode = 'RELEVANCE' | 'DISTANCE_ASC' | 'PRICE_ASC' | 'PRICE_DESC' | 'NAME_ASC';

export interface VenueSearchParams {
  q?: string;
  city?: string;
  sport?: string;
  latitude?: number;
  longitude?: number;
  radiusKm?: number;
  minPricePaise?: number;
  maxPricePaise?: number;
  amenityIds?: string[];
  date?: string;
  startTime?: string;
  endTime?: string;
  sort?: SortMode;
  page?: number;
  size?: number;
}

function buildQuery(params: VenueSearchParams): string {
  const sp = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v === undefined || v === null || v === '') return;
    if (Array.isArray(v)) {
      v.forEach((item) => {
        if (item) sp.append(k, String(item));
      });
    } else {
      sp.set(k, String(v));
    }
  });
  const qs = sp.toString();
  return qs ? `?${qs}` : '';
}

export async function fetchDiscoverySports(): Promise<SportDto[]> {
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/sports`, { cache: 'no-store' });
  if (!res.ok) throw new Error('Failed to fetch sports');
  return res.json();
}

export async function fetchDiscoveryAmenities(): Promise<AmenityDto[]> {
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/amenities`, { cache: 'no-store' });
  if (!res.ok) throw new Error('Failed to fetch amenities');
  return res.json();
}

export async function fetchDiscoveryCities(): Promise<string[]> {
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/cities`, { cache: 'no-store' });
  if (!res.ok) throw new Error('Failed to fetch cities');
  return res.json();
}

export async function searchVenues(params: VenueSearchParams): Promise<DiscoveryPageResponse> {
  const query = buildQuery(params);
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/venues${query}`, { cache: 'no-store' });
  if (!res.ok) {
    let message = 'Failed to search venues';
    try {
      const body = await res.json();
      if (body?.message) message = body.message;
    } catch {
      // ignore parse error
    }
    throw new Error(message);
  }
  return res.json();
}

export async function fetchPublicVenue(venueId: string): Promise<VenueDetailDto> {
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/venues/${venueId}`, { cache: 'no-store' });
  if (!res.ok) throw new Error('Venue not found');
  return res.json();
}

export async function fetchPublicVenueGrounds(venueId: string): Promise<PublicGroundDto[]> {
  const res = await fetch(`${getApiBaseUrl()}/api/v1/discovery/venues/${venueId}/grounds`, { cache: 'no-store' });
  if (!res.ok) throw new Error('Failed to fetch grounds');
  return res.json();
}
