export type AssistedBookingSource =
  | 'WALK_IN'
  | 'PHONE'
  | 'WHATSAPP'
  | 'OWNER_CREATED'
  | 'EXTERNAL'
  | 'STAFF_POS';

export type OfflinePaymentMethod = 'CASH' | 'UPI_OFFLINE';

export type BookingPaymentStatus = 'UNPAID' | 'PARTIALLY_PAID' | 'PAID';

export interface PosGround {
  groundId: string;
  name: string;
  sportName: string;
  sportCode: string;
  groundType: string;
  groundStatus: string;
  slotDurationMinutes: number;
  capacity: number;
}

export interface PosVenue {
  venueId: string;
  name: string;
  city: string;
  timezone: string;
  venueStatus: string;
  grounds: PosGround[];
}

export interface PosSlot {
  startTime: string;
  endTime: string;
  status: 'AVAILABLE' | 'UNAVAILABLE' | 'UNPRICED' | 'CLOSED' | 'PAST';
  pricePaise: number | null;
  walkInEligible: boolean;
  inProgressWalkIn: boolean;
}

export interface PosAvailabilityResponse {
  groundId: string;
  groundName: string;
  venueId: string;
  venueName: string;
  date: string;
  timezone: string;
  slotDurationMinutes: number;
  totalSlots: number;
  availableSlots: number;
  serverTime: string;
  slots: PosSlot[];
}

export interface BookingPriceQuoteResponse {
  groundId: string;
  groundName: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  startTime: string;
  endTime: string;
  durationMinutes: number;
  ruleBreakdown: Array<{
    pricingRuleId: string;
    ruleName: string;
    ruleType: string;
    amountPaise: number;
  }>;
  totalPricePaise: number;
  currency: string;
  available: boolean;
  unavailableReason: string | null;
  inProgressWalkInEligible: boolean;
  quotedAt: string;
}

export interface CustomerLookupSummary {
  customerId: string;
  fullName: string;
  phone: string | null;
}

export interface CustomerLookupResponse {
  found: boolean;
  customer: CustomerLookupSummary | null;
}

export interface PaymentRecordItem {
  paymentId: string;
  bookingId: string;
  amountPaise: number;
  currency: string;
  paymentMethod: OfflinePaymentMethod;
  verificationType: 'STAFF_RECORDED' | 'GATEWAY_VERIFIED';
  status: 'RECORDED' | 'VOIDED';
  externalTransactionRef: string | null;
  notes: string | null;
  recordedByUserId: string | null;
  recordedByName: string | null;
  receivedAt: string;
  createdAt: string;
}

export interface AssistedBookingResponse {
  bookingId: string;
  bookingReference: string;
  reservationId: string;
  tenantId: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  groundId: string;
  groundName: string;
  sportName: string;
  startTime: string;
  endTime: string;
  localStartTime: string;
  localEndTime: string;
  durationMinutes: number;
  reservationStatus: 'HELD' | 'PAYMENT_PENDING' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED';
  bookingSource: string;
  guestCustomer: boolean;
  customerId: string | null;
  customerName: string | null;
  customerPhone: string | null;
  customerEmail: string | null;
  createdByUserId: string | null;
  createdByName: string | null;
  notes: string | null;
  externalPlatformName: string | null;
  externalBookingReference: string | null;
  priceSnapshotPaise: number;
  collectedPaise: number;
  outstandingPaise: number;
  currency: string;
  paymentStatus: BookingPaymentStatus;
  payments: PaymentRecordItem[] | null;
  cancellable: boolean;
  canRecordPayment: boolean;
  receiptDisclaimer: string;
  confirmedAt: string | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  createdAt: string;
  receiptGeneratedAt: string;
}

export interface PosBookingListResponse {
  bookings: AssistedBookingResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface PosDailySummaryResponse {
  tenantId: string;
  venueId: string;
  venueName: string;
  venueTimezone: string;
  date: string;
  financialsVisible: boolean;
  createdAssistedBookingsCount: number;
  createdOnlineBookingsCount: number;
  createdWalkInCount: number;
  createdPhoneCount: number;
  createdWhatsAppCount: number;
  createdOwnerCreatedCount: number;
  createdExternalCount: number;
  scheduledConfirmedCount: number;
  scheduledCancelledCount: number;
  scheduledAssistedCount: number;
  scheduledConfirmedBookingValuePaise: number | null;
  scheduledOutstandingBalancePaise: number | null;
  paymentsReceivedTodayTotalPaise: number | null;
  paymentsReceivedTodayCashPaise: number | null;
  paymentsReceivedTodayUpiOfflinePaise: number | null;
  paymentBasisDisclaimer: string | null;
  generatedAt: string;
}

export interface CreateAssistedBookingPayload {
  groundId: string;
  startTime: string;
  endTime: string;
  source: AssistedBookingSource;
  customer: {
    customerId: string | null;
    name?: string | null;
    phone?: string | null;
    email?: string | null;
  };
  notes?: string | null;
  externalPlatformName?: string | null;
  externalBookingReference?: string | null;
  expectedPricePaise?: number | null;
  initialPayment?: {
    method: OfflinePaymentMethod;
    amountPaise: number;
    externalTransactionRef?: string | null;
    notes?: string | null;
  } | null;
}

export interface RecordOfflinePaymentPayload {
  method: OfflinePaymentMethod;
  amountPaise: number;
  currency?: string;
  externalTransactionRef?: string | null;
  notes?: string | null;
}
