'use client';

import React from 'react';
import type { TenantMembership } from '@/types/auth';
import type { Venue } from '@/types/venue';
import type { CalendarViewMode } from '@/types/calendar';
import type { CalendarSyncState } from '@/types/realtime';
import { formatDateHeader, formatMonthTitle } from '@/lib/calendar/timezone';
import { CalendarConnectionStatus } from './CalendarConnectionStatus';

interface CalendarToolbarProps {
  memberships: TenantMembership[];
  selectedTenantId: string;
  onTenantChange: (tenantId: string) => void;
  venues: Venue[];
  selectedVenueId: string;
  onVenueChange: (venueId: string) => void;
  venueTimezone: string;
  viewMode: CalendarViewMode;
  onViewModeChange: (mode: CalendarViewMode) => void;
  anchorDate: string;
  onDateChange: (dateStr: string) => void;
  onPrev: () => void;
  onNext: () => void;
  onToday: () => void;
  onRefresh: () => void;
  isRefreshing: boolean;
  lastRefreshedAt: Date | null;
  syncState: CalendarSyncState;
  isStale: boolean;
  onRetryConnection?: () => void;
  canMutate: boolean;
  onAddMaintenance: () => void;
  canCreateBooking?: boolean;
  onCreateBooking?: () => void;
}

export function CalendarToolbar({
  memberships,
  selectedTenantId,
  onTenantChange,
  venues,
  selectedVenueId,
  onVenueChange,
  venueTimezone,
  viewMode,
  onViewModeChange,
  anchorDate,
  onDateChange,
  onPrev,
  onNext,
  onToday,
  onRefresh,
  isRefreshing,
  lastRefreshedAt,
  syncState,
  isStale,
  onRetryConnection,
  canMutate,
  onAddMaintenance,
  canCreateBooking = false,
  onCreateBooking,
}: CalendarToolbarProps) {
  const titleLabel =
    viewMode === 'month'
      ? formatMonthTitle(anchorDate, venueTimezone)
      : formatDateHeader(anchorDate, venueTimezone);

  return (
    <div className="bg-white rounded-xl border border-gray-200 p-4 shadow-xs space-y-3">
      {/* Top row: Tenant, Venue, Primary Actions */}
      <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          {memberships.length > 0 && (
            <div>
              <label htmlFor="cal-tenant-select" className="block text-[10px] font-semibold uppercase tracking-wide text-gray-500">
                Facility Tenant
              </label>
              <select
                id="cal-tenant-select"
                value={selectedTenantId}
                onChange={(e) => onTenantChange(e.target.value)}
                className="mt-0.5 rounded-lg border border-gray-300 bg-white px-3 py-1.5 text-sm font-medium text-gray-800 focus:border-brand-500 focus:outline-none"
              >
                {memberships.map((m) => (
                  <option key={m.tenantId} value={m.tenantId}>
                    {m.businessName} ({m.role})
                  </option>
                ))}
              </select>
            </div>
          )}

          <div>
            <label htmlFor="cal-venue-select" className="block text-[10px] font-semibold uppercase tracking-wide text-gray-500">
              Venue ({venueTimezone})
            </label>
            <select
              id="cal-venue-select"
              value={selectedVenueId}
              onChange={(e) => onVenueChange(e.target.value)}
              disabled={venues.length === 0}
              className="mt-0.5 rounded-lg border border-gray-300 bg-white px-3 py-1.5 text-sm font-medium text-gray-800 focus:border-brand-500 focus:outline-none disabled:bg-gray-100"
            >
              {venues.length === 0 ? (
                <option value="">No venues</option>
              ) : (
                venues.map((v) => (
                  <option key={v.id} value={v.id}>
                    {v.name} — {v.city}
                  </option>
                ))
              )}
            </select>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <CalendarConnectionStatus
            syncState={syncState}
            isStale={isStale}
            lastRefreshedAt={lastRefreshedAt}
            onRetryConnection={onRetryConnection}
          />
          <button
            type="button"
            onClick={onRefresh}
            disabled={isRefreshing}
            className="inline-flex items-center gap-1.5 rounded-lg border border-gray-300 bg-white px-3 py-2 text-xs font-semibold text-gray-700 hover:bg-gray-50 disabled:opacity-50"
          >
            <span className={isRefreshing ? 'animate-spin inline-block' : ''}>↻</span>
            <span>{isRefreshing ? 'Syncing...' : 'Refresh'}</span>
          </button>

          {canCreateBooking && onCreateBooking && (
            <button
              type="button"
              onClick={onCreateBooking}
              disabled={!selectedVenueId}
              className="inline-flex items-center gap-1.5 rounded-lg bg-brand-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-brand-700 shadow-xs disabled:opacity-50"
            >
              <span>+ Create Booking</span>
            </button>
          )}

          {canMutate && (
            <button
              type="button"
              onClick={onAddMaintenance}
              disabled={!selectedVenueId}
              className="inline-flex items-center gap-1.5 rounded-lg bg-red-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-red-700 shadow-xs disabled:opacity-50"
            >
              <span>🔧 + Add Maintenance</span>
            </button>
          )}
        </div>
      </div>

      {/* Bottom row: Navigation, Date Picker, View Switcher */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pt-3 border-t border-gray-100">
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-lg border border-gray-300 bg-white overflow-hidden">
            <button
              type="button"
              onClick={onPrev}
              aria-label="Previous range"
              className="px-3 py-1.5 text-xs font-semibold text-gray-700 hover:bg-gray-50 border-r border-gray-200"
            >
              &larr; Prev
            </button>
            <button
              type="button"
              onClick={onToday}
              className="px-3 py-1.5 text-xs font-semibold text-brand-700 hover:bg-brand-50 border-r border-gray-200"
            >
              Today
            </button>
            <button
              type="button"
              onClick={onNext}
              aria-label="Next range"
              className="px-3 py-1.5 text-xs font-semibold text-gray-700 hover:bg-gray-50"
            >
              Next &rarr;
            </button>
          </div>

          <input
            type="date"
            aria-label="Jump to date"
            value={anchorDate}
            onChange={(e) => e.target.value && onDateChange(e.target.value)}
            className="rounded-lg border border-gray-300 px-2.5 py-1.5 text-xs font-medium text-gray-700 focus:border-brand-500 focus:outline-none"
          />

          <h2 className="text-sm sm:text-base font-bold text-gray-900 ml-1">{titleLabel}</h2>
        </div>

        {/* View switcher */}
        <div
          className="inline-flex rounded-lg border border-gray-300 bg-gray-100 p-0.5"
          role="group"
          aria-label="Calendar view mode"
        >
          {(['day', 'week', 'month'] as CalendarViewMode[]).map((mode) => (
            <button
              key={mode}
              type="button"
              onClick={() => onViewModeChange(mode)}
              className={`px-3.5 py-1.5 text-xs font-semibold rounded-md capitalize transition-colors ${
                viewMode === mode
                  ? 'bg-white text-brand-700 shadow-xs'
                  : 'text-gray-600 hover:text-gray-900'
              }`}
            >
              {mode}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
