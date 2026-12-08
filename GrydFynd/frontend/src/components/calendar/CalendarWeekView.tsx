'use client';

import React, { useMemo } from 'react';
import type { CalendarEventItem, CalendarGround } from '@/types/calendar';
import {
  addDaysToDateStr,
  formatShortDay,
  getMondayOfWeek,
  getTodayDateStr,
  toVenueIsoStartOfDay,
} from '@/lib/calendar/timezone';
import { CalendarEventCard } from './CalendarEvent';

interface CalendarWeekViewProps {
  anchorDate: string;
  venueTimezone: string;
  grounds: CalendarGround[];
  events: CalendarEventItem[];
  onSelectEvent: (event: CalendarEventItem) => void;
  onSelectDay: (dateStr: string) => void;
}

export function CalendarWeekView({
  anchorDate,
  venueTimezone,
  grounds,
  events,
  onSelectEvent,
  onSelectDay,
}: CalendarWeekViewProps) {
  const monday = getMondayOfWeek(anchorDate);
  const weekDays = useMemo(
    () => Array.from({ length: 7 }, (_, i) => addDaysToDateStr(monday, i)),
    [monday]
  );
  const todayStr = getTodayDateStr(venueTimezone);

  const eventsByDay = useMemo(() => {
    const map = new Map<string, CalendarEventItem[]>();
    weekDays.forEach((d) => {
      const startMs = new Date(toVenueIsoStartOfDay(d, venueTimezone)).getTime();
      const endMs = new Date(toVenueIsoStartOfDay(addDaysToDateStr(d, 1), venueTimezone)).getTime();
      const matching = events.filter((ev) => {
        const es = new Date(ev.startTime).getTime();
        const ee = new Date(ev.endTime).getTime();
        return es < endMs && ee > startMs;
      });
      map.set(d, matching);
    });
    return map;
  }, [weekDays, events, venueTimezone]);

  return (
    <div className="bg-white rounded-xl border border-gray-200 shadow-xs overflow-hidden">
      <div className="px-4 py-2.5 bg-gray-50 border-b border-gray-200 flex items-center justify-between text-xs text-gray-600">
        <span>
          Week view (Monday start) • Showing {grounds.length} ground{grounds.length === 1 ? '' : 's'}
        </span>
        <span>Click any day header to open multi-ground Day view</span>
      </div>

      <div className="overflow-x-auto">
        <div className="grid grid-cols-7 min-w-[840px] divide-x divide-gray-200">
          {weekDays.map((dayStr) => {
            const { weekday, dayNum } = formatShortDay(dayStr, venueTimezone);
            const isToday = dayStr === todayStr;
            const dayEvents = eventsByDay.get(dayStr) ?? [];

            return (
              <div key={dayStr} className="min-h-[380px] flex flex-col">
                <button
                  type="button"
                  onClick={() => onSelectDay(dayStr)}
                  className={`p-2.5 border-b border-gray-200 text-left hover:bg-brand-50/60 transition-colors ${
                    isToday ? 'bg-brand-50' : 'bg-gray-50/70'
                  }`}
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold uppercase text-gray-500">
                      {weekday}
                    </span>
                    <span
                      className={`inline-flex items-center justify-center w-6 h-6 rounded-full text-xs font-bold ${
                        isToday ? 'bg-brand-600 text-white' : 'text-gray-900'
                      }`}
                    >
                      {dayNum}
                    </span>
                  </div>
                  <p className="text-[10px] text-gray-500 mt-1">
                    {dayEvents.length} event{dayEvents.length === 1 ? '' : 's'}
                  </p>
                </button>

                <div className="flex-1 p-2 space-y-1.5 bg-white">
                  {dayEvents.length === 0 ? (
                    <p className="text-[11px] text-gray-400 text-center py-6">No bookings</p>
                  ) : (
                    dayEvents.map((ev) => (
                      <div key={ev.reservationId} className="min-h-[54px]">
                        <CalendarEventCard
                          event={ev}
                          timeZone={venueTimezone}
                          onSelect={onSelectEvent}
                        />
                      </div>
                    ))
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
}
