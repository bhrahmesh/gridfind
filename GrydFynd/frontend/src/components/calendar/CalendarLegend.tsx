'use client';

import React from 'react';

const LEGEND_ITEMS = [
  { status: 'CONFIRMED', label: 'Confirmed', icon: '✓', dot: 'bg-emerald-500', badge: 'bg-emerald-50 text-emerald-800 border-emerald-200' },
  { status: 'HELD', label: 'Hold Active', icon: '⏳', dot: 'bg-amber-500', badge: 'bg-amber-50 text-amber-800 border-amber-200' },
  { status: 'PAYMENT_PENDING', label: 'Payment Pending', icon: '₹', dot: 'bg-blue-500', badge: 'bg-blue-50 text-blue-800 border-blue-200' },
  { status: 'MAINTENANCE', label: 'Maintenance', icon: '🔧', dot: 'bg-red-500', badge: 'bg-red-50 text-red-800 border-red-200' },
  { status: 'CANCELLED', label: 'Cancelled', icon: '✕', dot: 'bg-gray-400', badge: 'bg-gray-100 text-gray-600 border-gray-300' },
  { status: 'EXPIRED', label: 'Expired', icon: '⏱', dot: 'bg-slate-400', badge: 'bg-slate-100 text-slate-600 border-slate-300' },
];

export function CalendarLegend() {
  return (
    <div
      className="flex flex-wrap items-center gap-2 text-xs"
      aria-label="Calendar reservation status legend"
    >
      <span className="font-medium text-gray-500 mr-1">Legend:</span>
      {LEGEND_ITEMS.map((item) => (
        <span
          key={item.status}
          className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 font-medium ${item.badge}`}
        >
          <span className={`w-2 h-2 rounded-full ${item.dot}`} aria-hidden="true" />
          <span aria-hidden="true">{item.icon}</span>
          <span>{item.label}</span>
        </span>
      ))}
    </div>
  );
}
