import type { CalendarChangeNotification, CalendarChangeType } from '@/types/realtime';

const VALID_TYPES = new Set<CalendarChangeType>([
  'HOLD_CREATED',
  'HOLD_EXPIRED',
  'HOLD_CANCELLED',
  'BOOKING_CREATED',
  'BOOKING_CONFIRMED',
  'BOOKING_CANCELLED',
  'PAYMENT_RECORDED',
  'MAINTENANCE_CREATED',
  'MAINTENANCE_UPDATED',
  'MAINTENANCE_RELEASED',
  'VENUE_CONFIG_UPDATED',
]);

const MAX_SEEN_EVENT_IDS = 200;

export function parseAndValidateNotification(rawBody: string): CalendarChangeNotification | null {
  try {
    const parsed = JSON.parse(rawBody);
    if (!parsed || typeof parsed !== 'object') return null;
    if (parsed.schemaVersion !== 1) return null;
    if (typeof parsed.eventId !== 'string' || !parsed.eventId) return null;
    if (!VALID_TYPES.has(parsed.type)) return null;
    if (typeof parsed.tenantId !== 'string' || typeof parsed.venueId !== 'string') return null;
    return parsed as CalendarChangeNotification;
  } catch {
    return null;
  }
}

export class BoundedEventDeduplicator {
  private readonly queue: string[] = [];
  private readonly set = new Set<string>();

  hasSeen(eventId: string): boolean {
    if (this.set.has(eventId)) return true;
    this.set.add(eventId);
    this.queue.push(eventId);
    if (this.queue.length > MAX_SEEN_EVENT_IDS) {
      const oldest = this.queue.shift();
      if (oldest) this.set.delete(oldest);
    }
    return false;
  }

  clear() {
    this.queue.length = 0;
    this.set.clear();
  }
}

export interface CalendarScopeContext {
  tenantId: string;
  venueId: string;
  rangeFromIso: string;
  rangeToIso: string;
  selectedGroundIds: string[];
}

function intervalsOverlap(
  fromIso: string | null,
  toIso: string | null,
  rangeStartMs: number,
  rangeEndMs: number
): boolean {
  if (!fromIso || !toIso) return false;
  const s = new Date(fromIso).getTime();
  const e = new Date(toIso).getTime();
  if (Number.isNaN(s) || Number.isNaN(e)) return false;
  return s < rangeEndMs && e > rangeStartMs;
}

/**
 * Evaluates whether a server notification may affect the currently displayed calendar slice.
 * Intentionally ignores status/source filters so transitions into/out of filtered sets still refresh.
 */
export function isNotificationRelevant(
  notification: CalendarChangeNotification,
  scope: CalendarScopeContext
): boolean {
  if (notification.tenantId !== scope.tenantId || notification.venueId !== scope.venueId) {
    return false;
  }

  if (notification.fullVenueInvalidation) {
    return true;
  }

  if (
    scope.selectedGroundIds.length > 0 &&
    notification.groundId &&
    !scope.selectedGroundIds.includes(notification.groundId)
  ) {
    return false;
  }

  const rangeStartMs = new Date(scope.rangeFromIso).getTime();
  const rangeEndMs = new Date(scope.rangeToIso).getTime();
  if (Number.isNaN(rangeStartMs) || Number.isNaN(rangeEndMs)) {
    return true;
  }

  const primaryOverlaps = intervalsOverlap(
    notification.affectedFrom,
    notification.affectedTo,
    rangeStartMs,
    rangeEndMs
  );
  const previousOverlaps = intervalsOverlap(
    notification.previousFrom,
    notification.previousTo,
    rangeStartMs,
    rangeEndMs
  );

  return primaryOverlaps || previousOverlaps;
}
