'use client';

import React, { useMemo } from 'react';
import type {
  CalendarEventItem,
  CalendarGround,
  CalendarOperatingWindow,
} from '@/types/calendar';
import {
  addDaysToDateStr,
  getIsoDayOfWeek,
  getTodayDateStr,
  getVenueLocalDateAndMinutes,
  toVenueIsoStartOfDay,
} from '@/lib/calendar/timezone';
import { CalendarEventCard } from './CalendarEvent';

const HOUR_HEIGHT = 52; // px per hour
const HOURS = Array.from({ length: 24 }, (_, i) => i);

interface PositionedEvent {
  event: CalendarEventItem;
  topPx: number;
  heightPx: number;
  laneIndex: number;
  laneCount: number;
}

function layoutGroundEvents(
  events: CalendarEventItem[],
  dayStartMs: number,
  dayEndMs: number
): PositionedEvent[] {
  const clipped = events
    .map((ev) => {
      const s = Math.max(dayStartMs, new Date(ev.startTime).getTime());
      const e = Math.min(dayEndMs, new Date(ev.endTime).getTime());
      if (s >= e) return null;
      return { ev, startMs: s, endMs: e };
    })
    .filter((x): x is { ev: CalendarEventItem; startMs: number; endMs: number } => x !== null)
    .sort((a, b) => a.startMs - b.startMs || a.endMs - b.endMs);

  // Greedy interval lane assignment so cancelled + rebooked overlapping items sit side-by-side
  const laneEnds: number[] = [];
  const temp: Array<{ ev: CalendarEventItem; startMs: number; endMs: number; lane: number }> = [];

  for (const item of clipped) {
    let assigned = -1;
    for (let i = 0; i < laneEnds.length; i++) {
      if (laneEnds[i] <= item.startMs) {
        assigned = i;
        laneEnds[i] = item.endMs;
        break;
      }
    }
    if (assigned === -1) {
      assigned = laneEnds.length;
      laneEnds.push(item.endMs);
    }
    temp.push({ ...item, lane: assigned });
  }

  return temp.map((item) => {
    const overlapping = temp.filter(
      (other) => other.startMs < item.endMs && other.endMs > item.startMs
    );
    const maxLane = overlapping.reduce((m, o) => Math.max(m, o.lane), 0) + 1;
    const startMin = (item.startMs - dayStartMs) / 60000;
    const durMin = (item.endMs - item.startMs) / 60000;
    return {
      event: item.ev,
      topPx: (startMin / 60) * HOUR_HEIGHT,
      heightPx: Math.max(26, (durMin / 60) * HOUR_HEIGHT - 2),
      laneIndex: item.lane,
      laneCount: maxLane,
    };
  });
}

function parseTimeToMinutes(hhmmss: string): number {
  const [h, m] = hhmmss.split(':').map(Number);
  return h * 60 + m;
}

interface CalendarDayViewProps {
  anchorDate: string;
  venueTimezone: string;
  grounds: CalendarGround[];
  operatingHours: CalendarOperatingWindow[];
  events: CalendarEventItem[];
  canMutate: boolean;
  onSelectEvent: (event: CalendarEventItem) => void;
  onQuickMaintenance: (groundId: string, dateStr: string, startHHmm: string, endHHmm: string) => void;
}

export function CalendarDayView({
  anchorDate,
  venueTimezone,
  grounds,
  operatingHours,
  events,
  canMutate,
  onSelectEvent,
  onQuickMaintenance,
}: CalendarDayViewProps) {
  const nextDate = addDaysToDateStr(anchorDate, 1);
  const dayStartMs = new Date(toVenueIsoStartOfDay(anchorDate, venueTimezone)).getTime();
  const dayEndMs = new Date(toVenueIsoStartOfDay(nextDate, venueTimezone)).getTime();
  const dow = getIsoDayOfWeek(anchorDate);

  const isToday = getTodayDateStr(venueTimezone) === anchorDate;
  const nowMinutes = useMemo(() => {
    if (!isToday) return null;
    return getVenueLocalDateAndMinutes(new Date().toISOString(), venueTimezone).minutesFromMidnight;
  }, [isToday, venueTimezone]);

  const eventsByGround = useMemo(() => {
    const map = new Map<string, PositionedEvent[]>();
    grounds.forEach((g) => {
      const gEvents = events.filter((e) => e.groundId === g.groundId);
      map.set(g.groundId, layoutGroundEvents(gEvents, dayStartMs, dayEndMs));
    });
    return map;
  }, [grounds, events, dayStartMs, dayEndMs]);

  const getGroundOpenWindows = (groundId: string) => {
    const specific = operatingHours.filter((o) => o.groundId === groundId && o.dayOfWeek === dow);
    const rules =
      specific.length > 0
        ? specific
        : operatingHours.filter((o) => o.groundId === null && o.dayOfWeek === dow);
    return rules.filter((r) => !r.closed);
  };

  if (grounds.length === 0) {
    return (
      <div className="bg-white rounded-xl border border-gray-200 p-10 text-center text-sm text-gray-500">
        No grounds match the current filters for this venue.
      </div>
    );
  }

  return (
    <div className="bg-white rounded-xl border border-gray-200 shadow-xs overflow-hidden">
      <div className="overflow-x-auto">
        <div className="min-w-max">
          {/* Header row */}
          <div className="flex border-b border-gray-200 bg-gray-50 sticky top-0 z-20">
            <div className="w-20 shrink-0 px-2 py-3 text-[11px] font-semibold text-gray-500 border-r border-gray-200 text-center">
              Time ({venueTimezone.split('/').pop()})
            </div>
            {grounds.map((g) => {
              const openWins = getGroundOpenWindows(g.groundId);
              const hoursLabel =
                openWins.length > 0
                  ? openWins.map((w) => `${w.openTime.slice(0, 5)}–${w.closeTime.slice(0, 5)}`).join(', ')
                  : 'Closed today';
              return (
                <div
                  key={g.groundId}
                  className="w-60 sm:w-64 shrink-0 px-3 py-2.5 border-r border-gray-200 last:border-r-0"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-sm font-bold text-gray-900 truncate">{g.name}</span>
                    <span className="text-[10px] font-semibold px-1.5 py-0.5 rounded bg-brand-50 text-brand-700 border border-brand-200 shrink-0">
                      {g.sportName}
                    </span>
                  </div>
                  <p className="text-[11px] text-gray-500 mt-0.5">
                    {hoursLabel} • {g.slotDurationMinutes}m slots
                  </p>
                </div>
              );
            })}
          </div>

          {/* Grid body */}
          <div className="flex relative" style={{ height: `${HOURS.length * HOUR_HEIGHT}px` }}>
            {/* Time axis */}
            <div className="w-20 shrink-0 border-r border-gray-200 bg-gray-50/70 relative select-none">
              {HOURS.map((h) => (
                <div
                  key={h}
                  className="border-b border-gray-100 px-2 text-right text-[11px] font-medium text-gray-500 flex items-start justify-end pt-1"
                  style={{ height: `${HOUR_HEIGHT}px` }}
                >
                  {String(h).padStart(2, '0')}:00
                </div>
              ))}
            </div>

            {/* Ground resource columns */}
            {grounds.map((g) => {
              const openWins = getGroundOpenWindows(g.groundId);
              const positioned = eventsByGround.get(g.groundId) ?? [];

              return (
                <div
                  key={g.groundId}
                  className="w-60 sm:w-64 shrink-0 border-r border-gray-200 last:border-r-0 relative bg-gray-100/75"
                >
                  {/* Open operating windows highlight */}
                  {openWins.map((w, idx) => {
                    const startMin = parseTimeToMinutes(w.openTime);
                    const endMin = parseTimeToMinutes(w.closeTime);
                    const top = (startMin / 60) * HOUR_HEIGHT;
                    const height = ((endMin - startMin) / 60) * HOUR_HEIGHT;
                    return (
                      <div
                        key={idx}
                        className="absolute inset-x-0 bg-white pointer-events-none"
                        style={{ top: `${top}px`, height: `${height}px` }}
                      />
                    );
                  })}

                  {/* Hourly slot click targets */}
                  {HOURS.map((h) => {
                    const startHHmm = `${String(h).padStart(2, '0')}:00`;
                    const endHHmm = h < 23 ? `${String(h + 1).padStart(2, '0')}:00` : '23:59';
                    return (
                      <div
                        key={h}
                        onClick={() => {
                          if (canMutate) {
                            onQuickMaintenance(g.groundId, anchorDate, startHHmm, endHHmm);
                          }
                        }}
                        title={canMutate ? `Click to add maintenance on ${g.name} at ${startHHmm}` : undefined}
                        className={`border-b border-gray-100 relative z-10 ${
                          canMutate ? 'cursor-pointer hover:bg-brand-50/40' : ''
                        }`}
                        style={{ height: `${HOUR_HEIGHT}px` }}
                      />
                    );
                  })}

                  {/* Current time line */}
                  {nowMinutes !== null && (
                    <div
                      className="absolute inset-x-0 z-20 pointer-events-none flex items-center"
                      style={{ top: `${(nowMinutes / 60) * HOUR_HEIGHT}px` }}
                    >
                      <span className="w-2 h-2 rounded-full bg-red-600 -ml-1" />
                      <div className="flex-1 h-0.5 bg-red-500" />
                    </div>
                  )}

                  {/* Reservation events */}
                  {positioned.map((p) => {
                    const widthPct = 100 / p.laneCount;
                    const leftPct = p.laneIndex * widthPct;
                    return (
                      <div
                        key={p.event.reservationId}
                        className="absolute z-20 px-0.5"
                        style={{
                          top: `${p.topPx}px`,
                          height: `${p.heightPx}px`,
                          left: `${leftPct}%`,
                          width: `${widthPct}%`,
                        }}
                      >
                        <CalendarEventCard
                          event={p.event}
                          timeZone={venueTimezone}
                          compact={p.heightPx < 44}
                          onSelect={onSelectEvent}
                        />
                      </div>
                    );
                  })}
                </div>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
}
