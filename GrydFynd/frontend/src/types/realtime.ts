export type CalendarChangeType =
  | 'HOLD_CREATED'
  | 'HOLD_EXPIRED'
  | 'HOLD_CANCELLED'
  | 'BOOKING_CREATED'
  | 'BOOKING_CONFIRMED'
  | 'BOOKING_CANCELLED'
  | 'PAYMENT_RECORDED'
  | 'MAINTENANCE_CREATED'
  | 'MAINTENANCE_UPDATED'
  | 'MAINTENANCE_RELEASED'
  | 'VENUE_CONFIG_UPDATED';

export interface CalendarChangeNotification {
  schemaVersion: number;
  eventId: string;
  type: CalendarChangeType;
  tenantId: string;
  venueId: string;
  groundId: string | null;
  reservationId: string | null;
  affectedFrom: string | null;
  affectedTo: string | null;
  previousFrom: string | null;
  previousTo: string | null;
  fullVenueInvalidation: boolean;
  occurredAt: string;
}

export type CalendarSyncState =
  | 'live'
  | 'connecting'
  | 'reconnecting'
  | 'polling_fallback'
  | 'offline'
  | 'session_expired';
