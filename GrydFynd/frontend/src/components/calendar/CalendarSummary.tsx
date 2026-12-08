'use client';

import React from 'react';
import type { CalendarSummary as CalendarSummaryData } from '@/types/calendar';
import { formatMinutesAsHours } from '@/lib/calendar/timezone';

interface CalendarSummaryProps {
  summary: CalendarSummaryData | null;
  isLoading?: boolean;
}

export function CalendarSummary({ summary, isLoading }: CalendarSummaryProps) {
  if (isLoading && !summary) {
    return (
      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-6 gap-3">
        {[...Array(6)].map((_, idx) => (
          <div key={idx} className="h-20 rounded-xl bg-white border border-gray-200 animate-pulse p-4" />
        ))}
      </div>
    );
  }

  if (!summary) return null;

  const cards = [
    {
      label: 'Confirmed Bookings',
      value: String(summary.confirmedCount),
      sub: `${formatMinutesAsHours(summary.confirmedOperatingMinutes)} in op. hrs`,
      accent: 'text-emerald-700 bg-emerald-50 border-emerald-200',
    },
    {
      label: 'Active Holds',
      value: String(summary.heldCount),
      sub: `${formatMinutesAsHours(summary.heldOperatingMinutes)} held`,
      accent: 'text-amber-700 bg-amber-50 border-amber-200',
    },
    {
      label: 'Payment Pending',
      value: String(summary.paymentPendingCount),
      sub: `${formatMinutesAsHours(summary.paymentPendingOperatingMinutes)} pending`,
      accent: 'text-blue-700 bg-blue-50 border-blue-200',
    },
    {
      label: 'Maintenance Blocks',
      value: String(summary.maintenanceCount),
      sub: `${formatMinutesAsHours(summary.maintenanceOperatingMinutes)} in op. hrs`,
      accent: 'text-red-700 bg-red-50 border-red-200',
    },
    {
      label: 'Available Op. Hours',
      value: formatMinutesAsHours(summary.availableOperatingMinutes),
      sub: `of ${formatMinutesAsHours(summary.scheduledOperatingMinutes)} scheduled`,
      accent: 'text-gray-800 bg-white border-gray-200',
    },
    {
      label: 'Booking Utilization',
      value: `${summary.utilizationPercentage.toFixed(1)}%`,
      sub: `${summary.groundCount} ground${summary.groundCount === 1 ? '' : 's'} in scope`,
      accent: 'text-brand-800 bg-brand-50 border-brand-200',
    },
  ];

  return (
    <section aria-label="Operational calendar summary" className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
      {cards.map((card) => (
        <div
          key={card.label}
          className={`rounded-xl border px-3.5 py-3 shadow-xs ${card.accent}`}
        >
          <p className="text-[11px] font-medium uppercase tracking-wide opacity-80">{card.label}</p>
          <p className="text-xl font-bold mt-1">{card.value}</p>
          <p className="text-[11px] opacity-75 mt-0.5">{card.sub}</p>
        </div>
      ))}
    </section>
  );
}
