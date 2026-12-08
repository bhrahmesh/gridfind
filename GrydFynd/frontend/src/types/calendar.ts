export type CalendarReservationStatus =
  | 'HELD'
  | 'PAYMENT_PENDING'
  | 'CONFIRMED'
  | 'MAINTENANCE'
  | 'CANCELLED'
  | 'EXPIRED';

export type CalendarEventSource =
  | 'CUSTOMER_APP'
  | 'STAFF_POS'
  | 'PHONE'
  | 'WALK_IN'
  | 'WHATSAPP'
  | 'OWNER_CREATED'
  | 'EXTERNAL'
  | 'MAINTENANCE';

export type CalendarViewMode = 'day' | 'week' | 'month';

export interface CalendarGround {
  groundId: string;
  name: string;
  sportId: string;
  sportName: string;
  sportCode: string;
  sportIcon: string | null;
  groundType: string;
  groundStatus: string;
  slotDurationMinutes: number;
  capacity: number;
}

export interface CalendarOperatingWindow {
  groundId: string | null;
  dayOfWeek: number; // 1=Mon .. 7=Sun
  openTime: string;  // HH:mm:ss
  closeTime: string; // HH:mm:ss
  closed: boolean;
}

export interface CalendarEventItem {
  reservationId: string;
  bookingId: string | null;
  bookingReference: string | null;
  groundId: string;
  groundName: string;
  sportId: string;
  sportName: string;
  sportCode: string;
  startTime: string; // ISO-8601 in venue timezone
  endTime: string;   // ISO-8601 in venue timezone
  durationMinutes: number;
  status: CalendarReservationStatus;
  reservationType: string;
  source: string;
  title: string;
  pricePaise: number | null;
  currency: string | null;
  paymentStatus?: 'UNPAID' | 'PARTIALLY_PAID' | 'PAID' | null;
  expiresAt: string | null;
  maintenanceReason: string | null;
  createdAt: string;
}

export interface CalendarResponse {
  tenantId: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  from: string;
  to: string;
  serverTime: string;
  canMutate: boolean;
  grounds: CalendarGround[];
  operatingHours: CalendarOperatingWindow[];
  events: CalendarEventItem[];
}

export interface CalendarEventDetail {
  reservationId: string;
  bookingId: string | null;
  bookingReference: string | null;
  tenantId: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  groundId: string;
  groundName: string;
  sportName: string;
  sportCode: string;
  startTime: string;
  endTime: string;
  durationMinutes: number;
  status: CalendarReservationStatus;
  reservationType: string;
  source: string;
  pricePaise: number | null;
  collectedPaise?: number | null;
  outstandingPaise?: number | null;
  paymentStatus?: 'UNPAID' | 'PARTIALLY_PAID' | 'PAID' | null;
  currency: string | null;
  expiresAt: string | null;
  confirmedAt: string | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  guestCustomer?: boolean | null;
  customerName: string | null;
  customerPhone: string | null;
  customerEmail: string | null;
  externalPlatformName?: string | null;
  externalBookingReference?: string | null;
  maintenanceReason: string | null;
  notes: string | null;
  releasedAt: string | null;
  releaseReason: string | null;
  createdByName: string | null;
  createdAt: string;
  updatedAt: string;
  cancellable: boolean;
  editableMaintenance: boolean;
  releasableMaintenance: boolean;
}

export interface CalendarSummary {
  tenantId: string;
  venueId: string;
  venueTimezone: string;
  from: string;
  to: string;
  groundCount: number;
  confirmedCount: number;
  heldCount: number;
  paymentPendingCount: number;
  maintenanceCount: number;
  cancelledCount: number;
  expiredCount: number;
  scheduledOperatingMinutes: number;
  confirmedOperatingMinutes: number;
  heldOperatingMinutes: number;
  paymentPendingOperatingMinutes: number;
  maintenanceOperatingMinutes: number;
  availableOperatingMinutes: number;
  confirmedTotalMinutes: number;
  heldTotalMinutes: number;
  maintenanceTotalMinutes: number;
  utilizationPercentage: number;
}

export interface MaintenanceBlockResponse {
  reservationId: string;
  maintenanceId: string;
  tenantId: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  groundId: string;
  groundName: string;
  startTime: string;
  endTime: string;
  status: CalendarReservationStatus;
  reason: string;
  notes: string | null;
  createdByUserId: string;
  createdByName: string;
  updatedByName: string | null;
  releasedAt: string | null;
  releaseReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CalendarQueryParams {
  venueId?: string;
  from: string;
  to: string;
  groundIds?: string[];
  sportIds?: string[];
  statuses?: CalendarReservationStatus[];
  sources?: CalendarEventSource[];
}
