'use client';

import React from 'react';
import type {
  CalendarEventSource,
  CalendarGround,
  CalendarReservationStatus,
} from '@/types/calendar';

const STATUS_OPTIONS: Array<{ value: CalendarReservationStatus; label: string }> = [
  { value: 'CONFIRMED', label: 'Confirmed' },
  { value: 'HELD', label: 'Held' },
  { value: 'PAYMENT_PENDING', label: 'Payment Pending' },
  { value: 'MAINTENANCE', label: 'Maintenance' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'EXPIRED', label: 'Expired' },
];

const SOURCE_OPTIONS: Array<{ value: CalendarEventSource; label: string }> = [
  { value: 'CUSTOMER_APP', label: 'Online App' },
  { value: 'WALK_IN', label: 'Walk-in' },
  { value: 'PHONE', label: 'Phone' },
  { value: 'WHATSAPP', label: 'WhatsApp' },
  { value: 'OWNER_CREATED', label: 'Owner Created' },
  { value: 'EXTERNAL', label: 'External Manual' },
  { value: 'STAFF_POS', label: 'Staff POS' },
  { value: 'MAINTENANCE', label: 'Maintenance' },
];

interface CalendarFiltersProps {
  grounds: CalendarGround[];
  selectedGroundIds: string[];
  onGroundIdsChange: (ids: string[]) => void;
  selectedSportIds: string[];
  onSportIdsChange: (ids: string[]) => void;
  selectedStatuses: CalendarReservationStatus[];
  onToggleStatus: (status: CalendarReservationStatus) => void;
  selectedSources: CalendarEventSource[];
  onToggleSource: (source: CalendarEventSource) => void;
  hasActiveFilters: boolean;
  onClearFilters: () => void;
}

export function CalendarFilters({
  grounds,
  selectedGroundIds,
  onGroundIdsChange,
  selectedSportIds,
  onSportIdsChange,
  selectedStatuses,
  onToggleStatus,
  selectedSources,
  onToggleSource,
  hasActiveFilters,
  onClearFilters,
}: CalendarFiltersProps) {
  const uniqueSports = React.useMemo(() => {
    const map = new Map<string, { id: string; name: string }>();
    grounds.forEach((g) => {
      if (!map.has(g.sportId)) {
        map.set(g.sportId, { id: g.sportId, name: g.sportName });
      }
    });
    return Array.from(map.values());
  }, [grounds]);

  return (
    <div className="bg-white rounded-xl border border-gray-200 p-3.5 shadow-xs space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          {/* Ground selector */}
          <div className="flex items-center gap-2">
            <label htmlFor="cal-ground-filter" className="text-xs font-semibold text-gray-600">
              Ground:
            </label>
            <select
              id="cal-ground-filter"
              value={selectedGroundIds.length === 1 ? selectedGroundIds[0] : ''}
              onChange={(e) =>
                onGroundIdsChange(e.target.value ? [e.target.value] : [])
              }
              className="rounded-lg border border-gray-300 bg-white px-2.5 py-1.5 text-xs font-medium text-gray-700 focus:border-brand-500 focus:outline-none"
            >
              <option value="">All Grounds ({grounds.length})</option>
              {grounds.map((g) => (
                <option key={g.groundId} value={g.groundId}>
                  {g.name} ({g.sportName})
                </option>
              ))}
            </select>
          </div>

          {/* Sport selector */}
          {uniqueSports.length > 0 && (
            <div className="flex items-center gap-2">
              <label htmlFor="cal-sport-filter" className="text-xs font-semibold text-gray-600">
                Sport:
              </label>
              <select
                id="cal-sport-filter"
                value={selectedSportIds.length === 1 ? selectedSportIds[0] : ''}
                onChange={(e) =>
                  onSportIdsChange(e.target.value ? [e.target.value] : [])
                }
                className="rounded-lg border border-gray-300 bg-white px-2.5 py-1.5 text-xs font-medium text-gray-700 focus:border-brand-500 focus:outline-none"
              >
                <option value="">All Sports</option>
                {uniqueSports.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        {hasActiveFilters && (
          <button
            type="button"
            onClick={onClearFilters}
            className="text-xs font-semibold text-brand-700 hover:text-brand-800 hover:underline"
          >
            Reset Filters
          </button>
        )}
      </div>

      {/* Status & Source pill toggles */}
      <div className="flex flex-wrap items-center gap-x-6 gap-y-2 pt-2 border-t border-gray-100">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-[11px] font-semibold text-gray-500 mr-1">Status:</span>
          {STATUS_OPTIONS.map((opt) => {
            const active = selectedStatuses.includes(opt.value);
            return (
              <button
                key={opt.value}
                type="button"
                onClick={() => onToggleStatus(opt.value)}
                aria-pressed={active}
                className={`px-2.5 py-1 rounded-full text-[11px] font-medium border transition-colors ${
                  active
                    ? 'bg-brand-600 text-white border-brand-600'
                    : 'bg-gray-50 text-gray-700 border-gray-200 hover:bg-gray-100'
                }`}
              >
                {opt.label}
              </button>
            );
          })}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-[11px] font-semibold text-gray-500 mr-1">Source:</span>
          {SOURCE_OPTIONS.map((opt) => {
            const active = selectedSources.includes(opt.value);
            return (
              <button
                key={opt.value}
                type="button"
                onClick={() => onToggleSource(opt.value)}
                aria-pressed={active}
                className={`px-2.5 py-1 rounded-full text-[11px] font-medium border transition-colors ${
                  active
                    ? 'bg-gray-900 text-white border-gray-900'
                    : 'bg-gray-50 text-gray-700 border-gray-200 hover:bg-gray-100'
                }`}
              >
                {opt.label}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}
