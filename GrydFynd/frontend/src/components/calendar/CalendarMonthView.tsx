'use client';

import React, { useMemo } from 'react';
import type { CalendarEventItem } from '@/types/calendar';
import {
  addDaysToDateStr,
  getDaysInMonth,
  getIsoDayOfWeek,
  getTodayDateStr,
  toVenueIsoStartOfDay,
} from '@/lib/calendar/timezone';

const WEEKDAY_HEADERS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

interface CalendarMonthViewProps {
  anchorDate: string;
  venueTimezone: string;
  events: CalendarEventItem[];
  onSelectDay: (dateStr: string) => void;
}

export function CalendarMonthView({
  anchorDate,
  venueTimezone,
  events,
  onSelectDay,
}: CalendarMonthViewProps) {
  const days = useMemo(() => getDaysInMonth(anchorDate), [anchorDate]);
  const leadingEmpty = days.length > 0 ? getIsoDayOfWeek(days[0]) - 1 : 0;
  const todayStr = getTodayDateStr(venueTimezone);

  const dayStats = useMemo(() => {
    const map = new Map<
      string,
      { confirmed: number; held: number; pending: number; maintenance: number; cancelled: number }
    >();
    days.forEach((d) => {
      const startMs = new Date(toVenueIsoStartOfDay(d, venueTimezone)).getTime();
      const endMs = new Date(toVenueIsoStartOfDay(addDaysToDateStr(d, 1), venueTimezone)).getTime();
      const counts = { confirmed: 0, held: 0, pending: 0, maintenance: 0, cancelled: 0 };

      for (const ev of events) {
        const es = new Date(ev.startTime).getTime();
        const ee = new Date(ev.endTime).getTime();
        if (es < endMs && ee > startMs) {
          if (ev.status === 'CONFIRMED') counts.confirmed++;
          else if (ev.status === 'HELD') counts.held++;
          else if (ev.status === 'PAYMENT_PENDING') counts.pending++;
          else if (ev.status === 'MAINTENANCE') counts.maintenance++;
          else counts.cancelled++;
        }
      }
      map.set(d, counts);
    });
    return map;
  }, [days, events, venueTimezone]);

  return (
    <div className="bg-white rounded-xl border border-gray-200 shadow-xs overflow-hidden">
      <div className="px-4 py-2.5 bg-gray-50 border-b border-gray-200 flex items-center justify-between text-xs text-gray-600">
        <span>Month overview (Monday start)</span>
        <span>Select any date to inspect ground-by-ground schedule</span>
      </div>

      <div className="grid grid-cols-7 border-b border-gray-200 bg-gray-50/70">
        {WEEKDAY_HEADERS.map((h) => (
          <div key={h} className="py-2 text-center text-[11px] font-bold uppercase text-gray-500">
            {h}
          </div>
        ))}
      </div>

      <div className="grid grid-cols-7 divide-x divide-y divide-gray-200">
        {[...Array(leadingEmpty)].map((_, idx) => (
          <div key={`empty-${idx}`} className="min-h-[104px] bg-gray-50/40" />
        ))}

        {days.map((dayStr) => {
          const stats = dayStats.get(dayStr) ?? {
            confirmed: 0,
            held: 0,
            pending: 0,
            maintenance: 0,
            cancelled: 0,
          };
          const dayNum = Number(dayStr.slice(8, 10));
          const isToday = dayStr === todayStr;

          return (
            <button
              key={dayStr}
              type="button"
              onClick={() => onSelectDay(dayStr)}
              className={`min-h-[104px] p-2 text-left flex flex-col justify-between transition-colors hover:bg-brand-50/60 ${
                isToday ? 'bg-brand-50/40 ring-1 ring-inset ring-brand-300' : 'bg-white'
              }`}
            >
              <div className="flex items-center justify-between w-full">
                <span
                  className={`inline-flex items-center justify-center w-6 h-6 rounded-full text-xs font-bold ${
                    isToday ? 'bg-brand-600 text-white' : 'text-gray-800'
                  }`}
                >
                  {dayNum}
                </span>
                {stats.maintenance > 0 && (
                  <span className="text-[10px] font-bold text-red-700 bg-red-50 border border-red-200 px-1.5 py-0.5 rounded">
                    🔧 {stats.maintenance}
                  </span>
                )}
              </div>

              <div className="space-y-1 mt-2 w-full">
                {stats.confirmed > 0 && (
                  <div className="text-[11px] font-semibold bg-emerald-100 text-emerald-800 rounded px-1.5 py-0.5 truncate">
                    ✓ {stats.confirmed} Confirmed
                  </div>
                )}
                {stats.held > 0 && (
                  <div className="text-[11px] font-semibold bg-amber-100 text-amber-800 rounded px-1.5 py-0.5 truncate">
                    ⏳ {stats.held} Held
                  </div>
                )}
                {stats.pending > 0 && (
                  <div className="text-[11px] font-semibold bg-blue-100 text-blue-800 rounded px-1.5 py-0.5 truncate">
                    ₹ {stats.pending} Pending
                  </div>
                )}
                {stats.confirmed === 0 &&
                  stats.held === 0 &&
                  stats.pending === 0 &&
                  stats.maintenance === 0 && (
                    <span className="text-[10px] text-gray-400">Open</span>
                  )}
              </div>
            </button>
          );
        })}
      </div>
    </div>
  );
}
