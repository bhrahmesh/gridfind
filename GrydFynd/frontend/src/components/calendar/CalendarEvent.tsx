'use client';

import React from 'react';
import type { CalendarEventItem, CalendarReservationStatus } from '@/types/calendar';
import { formatPaise, formatTimeInZone } from '@/lib/calendar/timezone';

export const STATUS_STYLES: Record<
  CalendarReservationStatus,
  { bg: string; border: string; text: string; label: string; icon: string }
> = {
  CONFIRMED: {
    bg: 'bg-emerald-50 hover:bg-emerald-100',
    border: 'border-emerald-400 border-l-4 border-l-emerald-600',
    text: 'text-emerald-950',
    label: 'Confirmed',
    icon: '✓',
  },
  HELD: {
    bg: 'bg-amber-50 hover:bg-amber-100',
    border: 'border-amber-400 border-l-4 border-l-amber-500',
    text: 'text-amber-950',
    label: 'Hold Active',
    icon: '⏳',
  },
  PAYMENT_PENDING: {
    bg: 'bg-blue-50 hover:bg-blue-100',
    border: 'border-blue-400 border-l-4 border-l-blue-600',
    text: 'text-blue-950',
    label: 'Payment Pending',
    icon: '₹',
  },
  MAINTENANCE: {
    bg: 'bg-red-50 hover:bg-red-100',
    border: 'border-red-300 border-l-4 border-l-red-600',
    text: 'text-red-950',
    label: 'Maintenance',
    icon: '🔧',
  },
  CANCELLED: {
    bg: 'bg-gray-100/90 hover:bg-gray-200/80',
    border: 'border-gray-300 border-l-4 border-l-gray-400',
    text: 'text-gray-600 line-through decoration-gray-400',
    label: 'Cancelled',
    icon: '✕',
  },
  EXPIRED: {
    bg: 'bg-slate-100/90 hover:bg-slate-200/80',
    border: 'border-slate-300 border-l-4 border-l-slate-400',
    text: 'text-slate-600',
    label: 'Expired',
    icon: '⏱',
  },
};

export const SOURCE_LABELS: Record<string, string> = {
  CUSTOMER_APP: 'ONLINE',
  STAFF_POS: 'POS',
  PHONE: 'PHONE',
  WALK_IN: 'WALK-IN',
  WHATSAPP: 'WHATSAPP',
  OWNER_CREATED: 'OWNER',
  EXTERNAL: 'EXTERNAL',
  MAINTENANCE: 'MAINT',
};

interface CalendarEventProps {
  event: CalendarEventItem;
  timeZone: string;
  compact?: boolean;
  onSelect: (event: CalendarEventItem) => void;
}

export function CalendarEventCard({
  event,
  timeZone,
  compact = false,
  onSelect,
}: CalendarEventProps) {
  const style = STATUS_STYLES[event.status] ?? STATUS_STYLES.CONFIRMED;
  const startLabel = formatTimeInZone(event.startTime, timeZone);
  const endLabel = formatTimeInZone(event.endTime, timeZone);
  const sourceTag = SOURCE_LABELS[event.source] ?? event.source;

  return (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        onSelect(event);
      }}
      aria-label={`${style.label}: ${event.title} on ${event.groundName} from ${startLabel} to ${endLabel}`}
      className={`w-full h-full text-left rounded-md border px-2 py-1 shadow-xs transition-colors overflow-hidden flex flex-col justify-between ${style.bg} ${style.border} ${style.text}`}
    >
      <div className="min-w-0">
        <div className="flex items-center justify-between gap-1 text-[11px] font-bold leading-tight">
          <span className="truncate flex items-center gap-1">
            <span aria-hidden="true">{style.icon}</span>
            <span className="truncate">{event.title}</span>
          </span>
          <span className="shrink-0 rounded bg-white/80 px-1 py-0.2 text-[9px] font-semibold uppercase tracking-wide text-gray-700 border border-gray-200">
            {sourceTag}
          </span>
        </div>

        {!compact && (
          <div className="mt-0.5 flex items-center justify-between gap-1 text-[10px] opacity-90">
            <span className="truncate">
              {startLabel} – {endLabel}
            </span>
            {event.pricePaise !== null && event.status !== 'MAINTENANCE' && (
              <span className="font-semibold shrink-0">{formatPaise(event.pricePaise)}</span>
            )}
          </div>
        )}
      </div>

      {!compact && (
        <div className="text-[10px] opacity-80 truncate">
          {style.label} • {event.groundName}
        </div>
      )}
    </button>
  );
}
