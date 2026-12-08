'use client';

import React from 'react';
import type { BookingResponse } from '@/types/booking';

interface BookingSummaryProps {
  booking: BookingResponse;
}

function formatTime(iso: string, timezone: string): string {
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: timezone,
  }).format(new Date(iso));
}

export function BookingSummary({ booking }: BookingSummaryProps) {
  const tz = booking.venueTimezone;

  return (
    <div className="rounded-xl border border-gray-200 bg-white p-6 shadow-sm space-y-4">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-bold text-gray-900">Booking Summary</h2>
        <span className="text-xs text-gray-500 font-mono">{booking.bookingReference}</span>
      </div>

      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm">
        <div>
          <dt className="text-gray-500">Venue</dt>
          <dd className="font-semibold text-gray-900">{booking.venueName}</dd>
        </div>
        <div>
          <dt className="text-gray-500">Ground</dt>
          <dd className="font-semibold text-gray-900">{booking.groundName}</dd>
        </div>
        <div>
          <dt className="text-gray-500">Start</dt>
          <dd className="font-semibold text-gray-900">{formatTime(booking.startTime, tz)}</dd>
        </div>
        <div>
          <dt className="text-gray-500">End</dt>
          <dd className="font-semibold text-gray-900">{formatTime(booking.endTime, tz)}</dd>
        </div>
        <div className="col-span-2 border-t border-gray-100 pt-3">
          <dt className="text-gray-500 text-xs">Amount Due</dt>
          <dd className="text-2xl font-extrabold text-green-700 mt-0.5">{booking.priceDisplay}</dd>
          <span className="text-[10px] text-gray-400">All prices incl. applicable taxes</span>
        </div>
      </dl>
    </div>
  );
}
