'use client';

import React, { useState } from 'react';
import type { GroundAvailabilityResponse } from '@/types/availability';
import { SlotCard } from './SlotCard';

interface AvailabilityGridProps {
  availability: GroundAvailabilityResponse;
  groundId?: string;
  venueId?: string;
  onSlotConflict?: (message: string) => void;
  onSelectNextDay?: () => void;
}

export function AvailabilityGrid({
  availability,
  groundId,
  venueId,
  onSlotConflict,
  onSelectNextDay,
}: AvailabilityGridProps) {
  const { slots, timezone, availableSlots, totalSlots } = availability;
  const [onlyAvailable, setOnlyAvailable] = useState(false);

  if (slots.length === 0) {
    return (
      <div className="rounded-2xl border border-slate-200 bg-slate-50 p-8 text-center text-slate-500">
        <p className="text-sm font-medium">This ground is closed on this day.</p>
        {onSelectNextDay && (
          <button
            type="button"
            onClick={onSelectNextDay}
            className="mt-3 btn-secondary text-xs px-4 py-2"
          >
            Check Tomorrow&apos;s Slots →
          </button>
        )}
      </div>
    );
  }

  const visibleSlots = onlyAvailable ? slots.filter((s) => s.status === 'AVAILABLE') : slots;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-slate-600">
          <span className="font-semibold text-brand-700">{availableSlots}</span> of {totalSlots} slots available
          <span className="text-xs text-slate-400 ml-2">({timezone})</span>
        </p>

        <div className="flex items-center gap-1.5 rounded-xl bg-slate-100 p-1">
          <button
            type="button"
            onClick={() => setOnlyAvailable(false)}
            className={`px-3 py-1 rounded-lg text-xs font-semibold transition-all ${
              !onlyAvailable ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            All Slots ({slots.length})
          </button>
          <button
            type="button"
            onClick={() => setOnlyAvailable(true)}
            className={`px-3 py-1 rounded-lg text-xs font-semibold transition-all ${
              onlyAvailable ? 'bg-brand-600 text-white shadow-sm' : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Available ({availableSlots})
          </button>
        </div>
      </div>

      {visibleSlots.length === 0 ? (
        <div className="rounded-2xl border border-slate-200 bg-slate-50 p-6 text-center space-y-2">
          <p className="text-sm text-slate-600 font-medium">No open slots remaining for this filter on the selected date.</p>
          {onSelectNextDay && (
            <button
              type="button"
              onClick={onSelectNextDay}
              className="btn-primary text-xs px-4 py-2"
            >
              View Tomorrow&apos;s Available Slots →
            </button>
          )}
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 gap-2.5">
          {visibleSlots.map((slot) => (
            <SlotCard
              key={slot.startTime}
              slot={slot}
              timezone={timezone}
              groundId={groundId}
              venueId={venueId}
              onSlotConflict={onSlotConflict}
            />
          ))}
        </div>
      )}
    </div>
  );
}
