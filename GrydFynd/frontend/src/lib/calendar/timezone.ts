/**
 * Venue-timezone-safe date & time utilities for the Owner Calendar.
 * Never assumes the browser's local timezone equals the venue's timezone.
 */

export function getTodayDateStr(timeZone: string): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());

  const y = parts.find((p) => p.type === 'year')?.value ?? '2026';
  const m = parts.find((p) => p.type === 'month')?.value ?? '01';
  const d = parts.find((p) => p.type === 'day')?.value ?? '01';
  return `${y}-${m}-${d}`;
}

export function getTimezoneOffsetString(dateStr: string, timeZone: string): string {
  // Probe midday UTC on that calendar date to obtain the IANA zone offset
  const [y, m, d] = dateStr.split('-').map(Number);
  const probe = new Date(Date.UTC(y, m - 1, d, 12, 0, 0));
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone,
    timeZoneName: 'longOffset',
  }).formatToParts(probe);

  const tzPart = parts.find((p) => p.type === 'timeZoneName')?.value ?? 'GMT';
  if (tzPart === 'GMT' || tzPart === 'UTC') return '+00:00';
  const match = tzPart.match(/GMT([+-]\d{2}:\d{2})/);
  return match ? match[1] : '+00:00';
}

export function toVenueIsoStartOfDay(dateStr: string, timeZone: string): string {
  const offset = getTimezoneOffsetString(dateStr, timeZone);
  return `${dateStr}T00:00:00${offset}`;
}

export function toVenueIsoDateTime(dateStr: string, timeHHmm: string, timeZone: string): string {
  const offset = getTimezoneOffsetString(dateStr, timeZone);
  const normalized = timeHHmm.length === 5 ? `${timeHHmm}:00` : timeHHmm;
  return `${dateStr}T${normalized}${offset}`;
}

export function addDaysToDateStr(dateStr: string, days: number): string {
  const [y, m, d] = dateStr.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d + days));
  return dt.toISOString().slice(0, 10);
}

/**
 * Week start convention: Monday (ISO-8601).
 */
export function getMondayOfWeek(dateStr: string): string {
  const [y, m, d] = dateStr.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const jsDay = dt.getUTCDay(); // 0=Sun .. 6=Sat
  const diffToMonday = jsDay === 0 ? -6 : 1 - jsDay;
  return addDaysToDateStr(dateStr, diffToMonday);
}

export function getMonthStart(dateStr: string): string {
  return `${dateStr.slice(0, 7)}-01`;
}

export function getNextMonthStart(dateStr: string): string {
  const [y, m] = dateStr.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m, 1)); // m is 1-based so Date.UTC(y, m, 1) is 1st of next month
  return dt.toISOString().slice(0, 10);
}

export function getDaysInMonth(dateStr: string): string[] {
  const start = getMonthStart(dateStr);
  const next = getNextMonthStart(dateStr);
  const days: string[] = [];
  let cur = start;
  while (cur < next) {
    days.push(cur);
    cur = addDaysToDateStr(cur, 1);
  }
  return days;
}

export function getIsoDayOfWeek(dateStr: string): number {
  const [y, m, d] = dateStr.split('-').map(Number);
  const jsDay = new Date(Date.UTC(y, m - 1, d)).getUTCDay();
  return jsDay === 0 ? 7 : jsDay; // 1=Mon .. 7=Sun
}

export function getVenueLocalDateAndMinutes(
  isoTimestamp: string,
  timeZone: string
): { dateStr: string; minutesFromMidnight: number } {
  const dt = new Date(isoTimestamp);
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(dt);

  const y = parts.find((p) => p.type === 'year')?.value ?? '2026';
  const m = parts.find((p) => p.type === 'month')?.value ?? '01';
  const d = parts.find((p) => p.type === 'day')?.value ?? '01';
  let h = Number(parts.find((p) => p.type === 'hour')?.value ?? '0');
  if (h === 24) h = 0;
  const min = Number(parts.find((p) => p.type === 'minute')?.value ?? '0');

  return {
    dateStr: `${y}-${m}-${d}`,
    minutesFromMidnight: h * 60 + min,
  };
}

export function formatTimeInZone(isoTimestamp: string, timeZone: string): string {
  return new Intl.DateTimeFormat('en-IN', {
    timeZone,
    hour: '2-digit',
    minute: '2-digit',
    hour12: true,
  }).format(new Date(isoTimestamp));
}

export function formatDateHeader(dateStr: string, timeZone: string): string {
  const offset = getTimezoneOffsetString(dateStr, timeZone);
  const dt = new Date(`${dateStr}T12:00:00${offset}`);
  return new Intl.DateTimeFormat('en-IN', {
    timeZone,
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  }).format(dt);
}

export function formatShortDay(dateStr: string, timeZone: string): { weekday: string; dayNum: string } {
  const offset = getTimezoneOffsetString(dateStr, timeZone);
  const dt = new Date(`${dateStr}T12:00:00${offset}`);
  const weekday = new Intl.DateTimeFormat('en-IN', { timeZone, weekday: 'short' }).format(dt);
  const dayNum = new Intl.DateTimeFormat('en-IN', { timeZone, day: 'numeric' }).format(dt);
  return { weekday, dayNum };
}

export function formatMonthTitle(dateStr: string, timeZone: string): string {
  const offset = getTimezoneOffsetString(dateStr, timeZone);
  const dt = new Date(`${dateStr}T12:00:00${offset}`);
  return new Intl.DateTimeFormat('en-IN', {
    timeZone,
    month: 'long',
    year: 'numeric',
  }).format(dt);
}

export function formatPaise(paise: number | null | undefined): string {
  if (paise === null || paise === undefined) return '—';
  const rupees = Math.round(paise / 100);
  return `₹${rupees.toLocaleString('en-IN')}`;
}

export function formatMinutesAsHours(minutes: number): string {
  const hrs = minutes / 60;
  return `${Number.isInteger(hrs) ? hrs : hrs.toFixed(1)} hrs`;
}
