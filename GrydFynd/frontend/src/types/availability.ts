// ── Availability types ────────────────────────────────────────────────────────

export type SlotStatus =
  | 'AVAILABLE'
  | 'UNAVAILABLE'
  | 'CLOSED'
  | 'UNPRICED'
  | 'PAST';

export interface SlotDto {
  startTime: string;   // ISO-8601 UTC instant
  endTime: string;     // ISO-8601 UTC instant
  status: SlotStatus;
  pricePaise: number | null;
  priceDisplay: string | null;
  currency: string;
}

export interface GroundAvailabilityResponse {
  groundId: string;
  groundName: string;
  venueId: string;
  venueName: string;
  date: string;         // YYYY-MM-DD
  timezone: string;
  slotDurationMinutes: number;
  totalSlots: number;
  availableSlots: number;
  slots: SlotDto[];
}
